/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Originally written for the Department of Family Medicine, McMaster University.
 * Portions contributed by Magenta Health.
 * Now maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.managers;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.List;

import org.apache.logging.log4j.Logger;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.crypto.encrypt.BytesEncryptor;
import org.springframework.security.crypto.encrypt.Encryptors;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DashboardDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.IndicatorTemplateDao;
import io.github.carlos_emr.carlos.commn.model.Dashboard;
import io.github.carlos_emr.carlos.commn.model.IndicatorTemplate;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.dashboard.display.beans.DashboardBean;
import io.github.carlos_emr.carlos.dashboard.display.beans.DrilldownBean;
import io.github.carlos_emr.carlos.dashboard.display.beans.IndicatorBean;
import io.github.carlos_emr.carlos.dashboard.factory.DashboardBeanFactory;
import io.github.carlos_emr.carlos.dashboard.factory.DrilldownBeanFactory;
import io.github.carlos_emr.carlos.dashboard.factory.IndicatorBeanFactory;
import io.github.carlos_emr.carlos.dashboard.handler.AbstractQueryHandler;
import io.github.carlos_emr.carlos.dashboard.handler.DrilldownQueryHandler;
import io.github.carlos_emr.carlos.dashboard.handler.ExcludeDemographicHandler;
import io.github.carlos_emr.carlos.dashboard.handler.ExportQueryHandler;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorQueryHandler;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorTemplateHandler;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorTemplateXML;
import io.github.carlos_emr.carlos.integration.dashboard.model.Clinic;
import io.github.carlos_emr.carlos.integration.dashboard.model.User;
import io.github.carlos_emr.carlos.integration.dashboard.model.User.Province;
import io.github.carlos_emr.carlos.report.data.QueryByExampleValidationException;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;

@Service
public class DashboardManagerImpl implements DashboardManager {


    // public enum ObjectName {
    // 	IndicatorTemplate, Dashboard
    // }

    @Autowired
    private SecurityInfoManager securityInfoManager;

    private ProviderDao providerDao;
    @Autowired
    private IndicatorTemplateDao indicatorTemplateDao;
    @Autowired
    private DashboardDao dashboardDao;

    @Autowired
    ClinicDAO clinicDAO;

    @Autowired
    private ObjectProvider<ExportQueryHandler> exportQueryHandlerProvider;

    @Autowired
    private ObjectProvider<DrilldownQueryHandler> drilldownQueryHandlerProvider;

    @Autowired
    private ObjectProvider<IndicatorQueryHandler> indicatorQueryHandlerProvider;

    @Autowired
    private DemographicExtDao demographicExtDao;

    private static final String REQUESTED_PROVIDER_ATTRIBUTE =
            DashboardManagerImpl.class.getName() + ".requestedProviderNo.";

    private Logger logger = MiscUtils.getLogger();

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired(required = false)
    void setProviderDao(ProviderDao providerDao) {
        this.providerDao = providerDao;
    }

    /**
     * Retrieves all the information for each Indicator Template query
     * that is stored in the indicatorTemplate db table.
     */
    @Override
    public List<IndicatorTemplate> getIndicatorLibrary(LoggedInInfo loggedInInfo, boolean sharedOnly) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardManager", SecurityInfoManager.WRITE, null)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorLibrary", null, null, null,
                    "User missing _dashboardManager role with write access");
            return null;
        }

        List<IndicatorTemplate> indicatorTemplates = null;

        if (!sharedOnly) {
            indicatorTemplates = indicatorTemplateDao.getNotSharedIndicatorTemplates();
        } else {
            indicatorTemplates = indicatorTemplateDao.getSharedIndicatorTemplates();
        }

        if (indicatorTemplates != null) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorLibrary", null, null, null,
                    "returning Indicator Template entries");
        } else {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorLibrary", null, null, null,
                    "Failed to find any Indicator Templates");
        }

        return indicatorTemplates;
    }

    @Override
    public List<IndicatorTemplate> getIndicatorLibrary(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardManager", SecurityInfoManager.WRITE, null)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorLibrary", null, null, null,
                    "User missing _dashboardManager role with write access");
            return null;
        }

        List<IndicatorTemplate> indicatorTemplates = null;

        indicatorTemplates = indicatorTemplateDao.getIndicatorTemplates();

        if (indicatorTemplates != null) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorLibrary", null, null, null,
                    "returning Indicator Template entries");
        } else {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorLibrary", null, null, null,
                    "Failed to find any Indicator Templates");
        }

        return indicatorTemplates;
    }

    @Override
    public IndicatorTemplate findIndicatorOfMetricSet(LoggedInInfo loggedInInfo, String metricSetName, String metricLabel) {
        boolean wholeChart = "null".equals(metricLabel);
        List<IndicatorTemplate> library = getIndicatorLibrary(loggedInInfo, wholeChart);
        if (library == null) {
            throw new SecurityException("missing required sec object (_dashboardManager)");
        }
        for (IndicatorTemplate indicator : library) {
            IndicatorTemplateHandler template = new IndicatorTemplateHandler(
                    loggedInInfo, indicator.getTemplate().getBytes(),
                    new ExcludeDemographicHandler(this, demographicExtDao));
            if (metricSetName.equals(template.getSharedMetricSetName())
                    && (wholeChart || metricLabel.equals(template.getIndicatorTemplateXML().getMetricLabel()))) {
                return indicator;
            }
        }
        return null;
    }

    /**
     * Returns ALL available Dashboards.
     */
    @Override
    public List<Dashboard> getDashboards(LoggedInInfo loggedInInfo) {

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardManager", SecurityInfoManager.READ, null)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getDashboards", null, null, null,
                    "User missing _dashboardManager role with read access");
            return null;
        }

        return dashboardDao.getDashboards();
    }

    /**
     * Returns Dashboards that are active.
     */
    @Override
    public List<Dashboard> getActiveDashboards(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardManager", SecurityInfoManager.READ, null)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getActiveDashboards", null, null, null,
                    "User missing _dashboardManager role with read access");
            return null;
        }

        return dashboardDao.getActiveDashboards();
    }

    /**
     * Add a new Dashboard entry or edit an old one.
     */
    @Override
    @Transactional
    public boolean addDashboard(LoggedInInfo loggedInInfo, Dashboard dashboard) {
        return addDashboard(loggedInInfo, dashboard, null);
    }

    @Override
    @Transactional
    public boolean addDashboard(LoggedInInfo loggedInInfo, Dashboard dashboard, String revision) {
        boolean success = Boolean.FALSE;

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardManager", SecurityInfoManager.WRITE, null)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.addDashboard", null, null, null,
                    "User missing _dashboardManager role with write access");
            return success;
        }

        boolean creating = dashboard.getId() == null;
        if (creating) {
            // all new Dashboards are active.
            dashboard.setActive(Boolean.TRUE);
            dashboard.setCreator(loggedInInfo.getLoggedInProviderNo());
            dashboard.setEdited(new Date());
            dashboardDao.persist(dashboard);
        } else if (!dashboardDao.updateMetadata(dashboard.getId(), dashboard.getName(),
                dashboard.getDescription(), new Date(), revision)) {
            return false;
        }

        if (dashboard.getId() > 0) {
            LogAction.addLog(loggedInInfo, "DashboardManager.addDashboard", "Dashboard", dashboard.getId() + "", null,
                    creating ? "Dashboard created" : "Dashboard updated");
            success = Boolean.TRUE;
        }

        return success;
    }

    /**
     * Toggles the Dashboard active boolean switch. True for active, false for not
     * active.
     */
    @Override
    public void toggleDashboardActive(LoggedInInfo loggedInInfo, int dashboardId, Boolean state) {
        toggleDashboardActive(loggedInInfo, dashboardId, state, null);
    }

    @Override
    public boolean toggleDashboardActive(LoggedInInfo loggedInInfo, int dashboardId, Boolean state, String revision) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardManager", SecurityInfoManager.WRITE, null)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.toggleDashboardActive", null, null, null,
                    "User missing _dashboardManager role with write access");
            return false;
        }

        if (dashboardDao.updateActive(dashboardId, state, new Date(), revision)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.toggleDashboardActive", "Dashboard", dashboardId + "", null,
                    "Dashboard active state set to " + state);
            return true;
        }
        return false;
    }

    /**
     * Retrieves an XML file from a servlet request object and then saves it to
     * the local file directory and finally writes an entry in the Indicator
     * Template db table.
     * <p>
     * Returns a JSON string: status=success, or status=error, message=[message]
     */
    @Override
    public String importIndicatorTemplate(LoggedInInfo loggedInInfo, byte[] bytearray) {
        ObjectNode message = objectMapper.createObjectNode();
        IndicatorTemplate indicatorTemplate = null;
        // Boolean isValid = Boolean.FALSE;

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardManager", SecurityInfoManager.WRITE, null)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.importIndicatorTemplate", null, null, null,
                    "User missing _dashboardManager role with write access");
            message.put("status", "error");
            message.put("message", "User missing _dashboardManager role with write access");

            return message.toString();
        }

        if (bytearray != null && bytearray.length > 0) {

            MiscUtils.getLogger().debug("Indicator XML Template: " + new String(bytearray));

            IndicatorTemplateHandler templateHandler = new IndicatorTemplateHandler();
            templateHandler.read(bytearray);

            if (templateHandler.isValidXML()) {
                try {
                    AbstractQueryHandler.validateIndicatorTemplateSql(
                            templateHandler.getIndicatorTemplateXML(), CarlosProperties.getInstance());
                    indicatorTemplate = templateHandler.getIndicatorTemplateEntity();
                } catch (QueryByExampleValidationException e) {
                    message.put("status", "error");
                    message.put("message", "Indicator template SQL rejected: " + e.getMessage());
                }
            } else {
                message.put("status", "error");
                message.put("message", templateHandler.getValidationMessage());
            }
        }

        if (indicatorTemplate != null) {
            this.indicatorTemplateDao.persist(indicatorTemplate);
            if (indicatorTemplate.getId() > 0) {
                message.put("status", "success");
                message.put("message", "Template imported successfully");
            } else {
                message.put("status", "error");
                message.put("message", "Failed to persist the Indicator Template");
            }
        }

        return message.toString();
    }

    /**
     * Overload method with a indicatorId list parameter.
     */
    @Override
    public boolean assignIndicatorToDashboard(LoggedInInfo loggedInInfo, int dashboardId, List<Integer> indicatorId) {
        boolean success = Boolean.FALSE;

        for (Integer id : indicatorId) {
            success = assignIndicatorToDashboard(loggedInInfo, dashboardId, id);
            if (!success) {
                break;
            }
        }

        return success;
    }

    /**
     * Assign an Indicator the Dashboard where the Indicator will be displayed.
     */
    @Override
    public boolean assignIndicatorToDashboard(LoggedInInfo loggedInInfo, int dashboardId, int indicatorId) {
        boolean success = Boolean.FALSE;
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardManager", SecurityInfoManager.WRITE, null)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.assignIndicatorToDashboard", null, null, null,
                    "User missing _dashboardManager role with write access");
            return success;
        }

        IndicatorTemplate indicatorTemplate = null;

        if (indicatorId > 0) {
            indicatorTemplate = indicatorTemplateDao.find(indicatorId);
        }

        if (indicatorTemplate != null) {

            if (dashboardId > 0) {
                indicatorTemplate.setDashboardId(dashboardId);
            } else {
                indicatorTemplate.setDashboardId(null);
            }

            indicatorTemplateDao.merge(indicatorTemplate);

            if (indicatorTemplate.getId() > 0) {
                success = Boolean.TRUE;
                LogAction.addLog(loggedInInfo, "DashboardManager.assignIndicatorToDashboard", "Indicator id: ",
                        indicatorId + "", null, " assigned to Dashboard id: " + dashboardId);
            }
        }

        return success;
    }

    /**
     * Returns the raw indicator template XML for download and editing.
     */
    @Override
    public String exportIndicatorTemplate(LoggedInInfo loggedInInfo, int indicatorId) {

        String template = null;

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardManager", SecurityInfoManager.READ, null)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.exportIndicatorTemplate", null, null, null,
                    "User missing _dashboardManager role with write access");
            return template;
        }

        IndicatorTemplate indicatorTemplate = indicatorTemplateDao.find(indicatorId);

        if (indicatorTemplate != null) {
            template = indicatorTemplate.getTemplate();
        }

        if (template != null) {
            LogAction.addLog(loggedInInfo, "DashboardManager.exportIndicatorTemplate", "Indicator Template",
                    indicatorTemplate.getId() + "", null,
                    "Exporting Indicator Template " + indicatorTemplate.getName());
        } else {
            LogAction.addLog(loggedInInfo, "DashboardManager.exportIndicatorTemplate", "Indicator Template",
                    indicatorTemplate.getId() + "", null,
                    "Failed to export Indicator Template " + indicatorTemplate.getName());
        }

        return template;
    }

    /**
     * Returns a List of ACTIVE Indicator Templates based on the DashboardId
     */
    @Override
    public List<IndicatorTemplate> getIndicatorTemplatesByDashboardId(LoggedInInfo loggedInInfo, int dashboardId) {
        List<IndicatorTemplate> indicatorTemplates = null;

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardDisplay", SecurityInfoManager.READ, null)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorTemplatesByDashboardId", null, null, null,
                    "User missing _dashboardManager role with write access");
            return indicatorTemplates;
        }

        if (dashboardId > 0) {
            indicatorTemplates = indicatorTemplateDao.getIndicatorTemplatesByDashboardId(dashboardId);
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorTemplatesByDashboardId",
                    "Indicator Template by Dashboard Id", dashboardId + "", null, "Returning Indicator List ");
        }

        return indicatorTemplates;
    }

    /**
     * Get an entire Dashboard, with all of its Indicators in a List parameter.
     */
    @Override
    public DashboardBean getDashboard(LoggedInInfo loggedInInfo, int dashboardId) {

        DashboardBean dashboardBean = null;

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardDisplay", SecurityInfoManager.READ, null)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getDashboard", null, null, null,
                    "User missing _dashboardManager role with write access");
            return dashboardBean;
        }

        Dashboard dashboardEntity = null;
        DashboardBeanFactory dashboardBeanFactory = null;

        if (dashboardId > 0) {
            dashboardEntity = dashboardDao.find(dashboardId);
        }

        if (dashboardEntity != null) {
            dashboardEntity.setIndicators(getIndicatorTemplatesByDashboardId(loggedInInfo, dashboardId));
            // Add the indicators and panels.
            dashboardBeanFactory = new DashboardBeanFactory(
                    loggedInInfo, dashboardEntity, null, indicatorQueryHandlerProvider::getObject);
        }

        if (dashboardBeanFactory != null) {
            dashboardBean = dashboardBeanFactory.getDashboardBean();
        }

        if (dashboardBean != null) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getDashboard", null, null, null,
                    "Returning Dashboard results for Dashboard ID " + dashboardId);
        } else {
            LogAction.addLog(loggedInInfo, "DashboardManager.getDashboard", null, null, null,
                    "Failed to return results for Dashboard ID " + dashboardId);
        }

        return dashboardBean;
    }

    /**
     * Get an Indicator Template by Id.
     */
    @Override
    public IndicatorTemplate getIndicatorTemplate(LoggedInInfo loggedInInfo, int indicatorTemplateId) {

        IndicatorTemplate indicatorTemplate = null;

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardDrilldown", SecurityInfoManager.READ, null)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorTemplate", null, null, null,
                    "User missing _dashboardDrilldown role with read access");
            return indicatorTemplate;
        }

        indicatorTemplate = indicatorTemplateDao.find(indicatorTemplateId);

        if (indicatorTemplate != null) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorTemplate", null, null, null,
                    "Returning Indicator Template Id " + indicatorTemplateId);
        } else {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorTemplate", null, null, null,
                    "Indicator Template Id " + indicatorTemplateId + " not found.");
        }

        return indicatorTemplate;
    }

    /**
     * Get the XML template that contains all the data and meta data for an
     * Indicator display.
     */
    @Override
    public IndicatorTemplateXML getIndicatorTemplateXML(LoggedInInfo loggedInInfo, int indicatorTemplateId) {

        IndicatorTemplateXML indicatorTemplateXML = null;

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardDrilldown", SecurityInfoManager.READ, null)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorTemplateXML", null, null, null,
                    "User missing _dashboardDrilldown role with read access");
            return indicatorTemplateXML;
        }

        IndicatorTemplate indicatorTemplate = getIndicatorTemplate(loggedInInfo, indicatorTemplateId);
        if (indicatorTemplate != null) {
            indicatorTemplateXML = new IndicatorTemplateHandler(
                    loggedInInfo, indicatorTemplate.getTemplate().getBytes(),
                    new ExcludeDemographicHandler(this, demographicExtDao))
                    .getIndicatorTemplateXML();
        }

        if (indicatorTemplateXML != null) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorTemplateXML", null, null, null,
                    "Returning IndicatorTemplateXML Id " + indicatorTemplateId);
        } else {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorTemplateXML", null, null, null,
                    "IndicatorTemplateXML Id " + indicatorTemplateId + " not found.");
        }

        return indicatorTemplateXML;
    }


    @Override
    public DrilldownBean getDrilldownData(LoggedInInfo loggedInInfo, int indicatorTemplateId, String metricLabel) {
        return getDrilldownData(loggedInInfo, indicatorTemplateId, null, metricLabel);
    }

    /**
     * Create a DrilldownBean that contains the query results requested from a
     * specific Indicator by ID.
     */
    @Override
    public DrilldownBean getDrilldownData(LoggedInInfo loggedInInfo, int indicatorTemplateId, String providerNo,
                                          String metricLabel) {

        DrilldownBean drilldownBean = null;
        DrilldownBeanFactory drilldownBeanFactory = null;

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardDrilldown", SecurityInfoManager.READ, null)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getDrilldownData", null, null, null,
                    "User missing _dashboardDrilldown role with read access");
            return drilldownBean;
        }

        IndicatorTemplate indicatorTemplate = getIndicatorTemplate(loggedInInfo, indicatorTemplateId);

        if (indicatorTemplate != null) {
            drilldownBeanFactory = new DrilldownBeanFactory(
                    loggedInInfo, indicatorTemplate, providerNo, metricLabel,
                    drilldownQueryHandlerProvider.getObject(),
                    new ExcludeDemographicHandler(this, demographicExtDao));
        }

        if (drilldownBeanFactory != null) {
            drilldownBean = drilldownBeanFactory.getDrilldownBean();
        }

        if (drilldownBean != null) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getDrilldownData", null, null, null,
                    "Returning Drill Down data for Indicator ID " + indicatorTemplateId);
        } else {
            LogAction.addLog(loggedInInfo, "DashboardManager.getDrilldownData", null, null, null,
                    "Indicator Drill Down data for Indicator ID " + indicatorTemplateId + " not found.");
        }

        return drilldownBean;

    }

    @Override
    public String exportDrilldownQueryResultsToCSV(LoggedInInfo loggedInInfo, int indicatorId) {
        return exportDrilldownQueryResultsToCSV(loggedInInfo, null, indicatorId);
    }

    @Override
    public String exportDrilldownQueryResultsToCSV(LoggedInInfo loggedInInfo, String providerNo, int indicatorId) {
        return exportDrilldownQueryResultsToCSV(loggedInInfo, providerNo, indicatorId, "null");
    }

    @Override
    public String exportDrilldownQueryResultsToCSV(LoggedInInfo loggedInInfo, String providerNo, int indicatorId, String metricLabel) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardDrilldown", SecurityInfoManager.READ, null)
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.READ, null)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.exportDrilldownQueryResultsToCSV", null, null, null,
                    "User missing _dashboardDrilldown or _demographic role with read access");
            return null;
        }

        IndicatorTemplateXML templateXML = getIndicatorTemplateXML(loggedInInfo, indicatorId);
        if (templateXML == null || (!"null".equals(metricLabel)
                && (metricLabel == null || !metricLabel.equals(templateXML.getMetricLabel())))) {
            return null;
        }
        if (providerNo != null) {
            templateXML.setProviderNo(providerNo);
        }

        ExportQueryHandler exportQueryHandler = exportQueryHandlerProvider.getObject();
        exportQueryHandler.setLoggedInInfo(loggedInInfo);
        exportQueryHandler.setParameters(templateXML.getDrilldownParameters(metricLabel));
        exportQueryHandler.setColumns(templateXML.getDrilldownExportColumns());
        exportQueryHandler.setRanges(templateXML.getDrilldownRanges());
        exportQueryHandler.setQuery(templateXML.getDrilldownQuery());
        exportQueryHandler.execute();

        String providerScope = providerNo == null ? "default" : providerNo;
        LogAction.addLogSynchronous(loggedInInfo, LogConst.EXPORT, "DashboardDrilldownCSV",
                String.valueOf(indicatorId), null,
                "indicatorId=" + indicatorId + "; providerScope=" + providerScope
                        + "; rows=" + exportQueryHandler.getExportedRowCount());

        return exportQueryHandler.getCsvFile();

    }

    /**
     * Get an Indicator Panel Bean with a fully executed query.
     */
    @Override
    public IndicatorBean getIndicatorPanel(LoggedInInfo loggedInInfo, int indicatorId) {

        IndicatorBean indicatorBean = null;
        IndicatorBeanFactory indicatorBeanFactory = null;

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardDrilldown", SecurityInfoManager.READ, null)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorPanel", null, null, null,
                    "User missing _dashboardDrilldown role with read access");
            return indicatorBean;
        }

        IndicatorTemplateXML indicatorTemplateXML = getIndicatorTemplateXML(loggedInInfo, indicatorId);

        // The id needs to be force set.
        if (indicatorTemplateXML != null) {
            indicatorTemplateXML.setId(indicatorId);
            indicatorBeanFactory = new IndicatorBeanFactory(indicatorTemplateXML, indicatorQueryHandlerProvider.getObject());
        }

        if (indicatorBeanFactory != null) {
            indicatorBean = indicatorBeanFactory.getIndicatorBean();
        }

        if (indicatorBean != null) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorPanel", null, null, null,
                    "Returning IndicatorBean ID " + indicatorId);
        } else {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorPanel", null, null, null,
                    "Failed to return IndicatorBean ID " + indicatorId);
        }

        return indicatorBean;
    }

    /**
     * Get an Indicator Panel Bean with a fully executed query.
     */
    @Override
    public IndicatorBean getIndicatorPanelForProvider(LoggedInInfo loggedInInfo, String providerNo, int indicatorId) {

        IndicatorBean indicatorBean = null;
        IndicatorBeanFactory indicatorBeanFactory = null;

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardDrilldown", SecurityInfoManager.READ, null)) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorPanelForProvider", null, null, null,
                    "User missing _dashboardDrilldown role with read access");
            return indicatorBean;
        }

        IndicatorTemplateXML indicatorTemplateXML = getIndicatorTemplateXML(loggedInInfo, indicatorId);

        // The id needs to be force set.
        if (indicatorTemplateXML != null) {
            indicatorTemplateXML.setProviderNo(providerNo);
            indicatorTemplateXML.setId(indicatorId);
            indicatorBeanFactory = new IndicatorBeanFactory(indicatorTemplateXML, indicatorQueryHandlerProvider.getObject());
        }

        if (indicatorBeanFactory != null) {
            indicatorBean = indicatorBeanFactory.getIndicatorBean();
        }

        if (indicatorBean != null) {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorPanelForProvider", null, null, null,
                    "Returning IndicatorBean ID " + indicatorId);
        } else {
            LogAction.addLog(loggedInInfo, "DashboardManager.getIndicatorPanelForProvider", null, null, null,
                    "Failed to return IndicatorBean ID " + indicatorId);
        }

        return indicatorBean;
    }

    // TODO add additional error check / filter class to carry out the following
    // methods.

    // TODO add check queries method.

    // TODO add duplicate Indicator Template upload check.

    // TODO add duplicate Dashboard name check.

    /**
     * Generates an encrypted launch URL for the Shared Outcomes Dashboard.
     * <p>
     * Encrypts clinic and user information using Spring Security Crypto (AES-256-CBC)
     * and returns a URL with Base64-encoded encrypted parameters. The encryption uses
     * a random initialization vector (IV) for each invocation, ensuring that the same
     * input produces different encrypted output each time for enhanced security.
     * <p>
     * The method validates that required configuration properties are present before
     * attempting encryption. If any required property is missing or encryption fails,
     * the method returns null to prevent exposing unencrypted or malformed data.
     *
     * @param loggedInInfo LoggedInInfo the current logged-in user context containing
     *                     provider information to be included in the encrypted payload
     * @return String the complete dashboard URL with encrypted parameters (e.g.,
     *         {@code "https://dashboard.example.com?encodedParams=BASE64_STRING&version=1.1"}),
     *         or null if the dashboard URL is not configured or encryption fails
     * @since 2026-01-28
     */
    @Override
    public String getSharedOutcomesDashboardLaunchURL(LoggedInInfo loggedInInfo) {

        String url = CarlosProperties.getInstance().getProperty("shared_outcomes_dashboard_url");
        if (url == null) {
            return null;
        }

        io.github.carlos_emr.carlos.commn.model.Clinic oClinic = clinicDAO.getClinic();
        Clinic clinic = new Clinic();
        clinic.setApplication("oscar");

        String clinicIdentifier = CarlosProperties.getInstance().getProperty("shared_outcomes_dashboard_clinic_id");

        if (clinicIdentifier == null || clinicIdentifier.length() == 0 || clinicIdentifier.length() > 42) {
            clinicIdentifier = oClinic.getClinicName();
        }

        clinic.setIdentifier(clinicIdentifier);

        clinic.setName(oClinic.getClinicName());

        Provider provider = loggedInInfo.getLoggedInProvider();

        User user = new User();
        user.setCity("");
        user.setFirstName(provider.getFirstName());
        // TODO: not sure yet how we want to implement this
        // user.setAuthorizedUsernameList(null);
        user.setLastName(provider.getLastName());
        user.setPostalCode("");
        user.setProvince(Province.ON);
        // user.setUniqueIdentifier(uniqueIdentifier);
        user.setUsername(provider.getProviderNo());
        // Shared Outcomes protocol role; keep independent of CARLOS namespace renames.
        user.setRole("provider");

        ObjectNode response = objectMapper.createObjectNode();
        response.set("clinic", objectMapper.valueToTree(clinic));
        response.set("user", objectMapper.valueToTree(user));

        String json = response.toString();

        logger.debug(json);

        String b64 = null;

        try {
            String password = CarlosProperties.getInstance().getProperty("shared_outcomes_dashboard_key");
            String salt = CarlosProperties.getInstance().getProperty("shared_outcomes_dashboard_salt");

            if (password == null || password.isEmpty()) {
                throw new IllegalArgumentException("shared_outcomes_dashboard_key property is required");
            }
            if (salt == null || salt.isEmpty()) {
                throw new IllegalArgumentException("shared_outcomes_dashboard_salt property is required");
            }
            if (!salt.matches("^[0-9a-fA-F]{32}$")) {
                throw new IllegalArgumentException(
                    "shared_outcomes_dashboard_salt must be exactly 32 hex characters (16 bytes). " +
                    "Generate with: openssl rand -hex 16");
            }

            BytesEncryptor encryptor = Encryptors.stronger(password, salt);
            byte[] encrypted = encryptor.encrypt(json.getBytes(StandardCharsets.UTF_8));
            b64 = Base64.getEncoder().encodeToString(encrypted);
        } catch (Exception e) {
            logger.error("Error encrypting shared dashboard URL parameters", e);
            return null;
        }

        if (b64 == null) {
            return null;
        }

        return url + "?" + "encodedParams=" + b64 + "&version=1.1";
    }

    /** Selects a provider only for this request; subsequent window requests carry their own parameter. */
    @Override
    public void setRequestedProviderNo(LoggedInInfo loggedInInfo, String providerNo) {
        HttpServletRequest request = dashboardRequest();
        if (request != null && loggedInInfo != null && loggedInInfo.getLoggedInProviderNo() != null
                && !loggedInInfo.getLoggedInProviderNo().isEmpty()) {
            String value = (providerNo == null || providerNo.isBlank())
                    ? ""
                    : IndicatorTemplateXML.validateProviderNo(providerNo, true);
            request.setAttribute(REQUESTED_PROVIDER_ATTRIBUTE + loggedInInfo.getLoggedInProviderNo(), value);
        }
    }

    /** Resolves this window's provider without retaining any login-wide mutable selection. */
    @Override
    public String getRequestedProviderNo(LoggedInInfo loggedInInfo) {
        HttpServletRequest request = dashboardRequest();
        if (request == null || loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null
                || loggedInInfo.getLoggedInProviderNo().isEmpty()) {
            return null;
        }
        String actor = loggedInInfo.getLoggedInProviderNo();
        Object scoped = request.getAttribute(REQUESTED_PROVIDER_ATTRIBUTE + actor);
        String provider = scoped instanceof String value ? value : request.getParameter("dashboardProviderNo");
        if (provider == null || provider.isBlank()) return null;
        if ("%".equals(provider)) {
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardChgUser", SecurityInfoManager.READ, null)) {
                throw new SecurityException("missing required sec object (_dashboardChgUser)");
            }
            if (ReportCohortAccessResolver.withSecurityManager(securityInfoManager)
                    .resolveAllowedProviderNos(loggedInInfo).isPresent()) {
                throw new SecurityException("missing required sec object (_site_access_privacy)");
            }
            return provider;
        }
        IndicatorTemplateXML.validateProviderNo(provider, false);
        if (!actor.equals(provider)) {
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardChgUser", SecurityInfoManager.READ, null)) {
                throw new SecurityException("missing required sec object (_dashboardChgUser)");
            }
            if (!this.providerDao.providerExists(provider)) {
                throw new IllegalArgumentException("Unknown dashboard providerNo");
            }
            if (!ReportCohortAccessResolver.withSecurityManager(securityInfoManager)
                    .isProviderInScope(loggedInInfo, provider)) {
                throw new SecurityException("missing required sec object (_site_access_privacy)");
            }
        }
        return provider;
    }

    private static HttpServletRequest dashboardRequest() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes page ? page.getRequest() : null;
    }

}
