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
package io.github.carlos_emr.carlos.dashboard.factory;

import java.util.Date;
import java.util.List;
import java.util.function.Supplier;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.beans.BeanUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.Dashboard;
import io.github.carlos_emr.carlos.commn.model.IndicatorTemplate;
import io.github.carlos_emr.carlos.dashboard.display.beans.DashboardBean;
import io.github.carlos_emr.carlos.dashboard.display.beans.PanelBean;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorQueryHandler;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Construct a DashboardBean
 * Add a IndicatorTemplateHandler and IndicatorTemplates to construct a full
 * Dashboard with the assigned Indicators by category and sub-category.
 * <p>
 * This class is chained together with the Indicator and PanelBean Factories to
 * create a full Dashboard from a list of Indicators and Dashboards.
 */
public class DashboardBeanFactory {

    private static Logger logger = MiscUtils.getLogger();
    private DashboardBean dashboardBean;
    private List<IndicatorTemplate> indicatorTemplates;
    private Dashboard dashboardEntity;
    private final Supplier<IndicatorQueryHandler> indicatorQueryHandlerSupplier;

    /**
     * Parameters cannot be null or empty. This will work if the Indicator Templates are pre-set into the
     * DashboardEntity Object.
     */
    public DashboardBeanFactory(LoggedInInfo loggedInInfo, Dashboard dashboardEntity) {
        this(loggedInInfo, dashboardEntity, null, null);
    }

    /**
     * Additional IndicatorTemplates parameter incase they are not preset in the Dashboard Entity.
     */
    public DashboardBeanFactory(LoggedInInfo loggedInInfo, Dashboard dashboardEntity, List<IndicatorTemplate> indicatorTemplates) {
        this(loggedInInfo, dashboardEntity, indicatorTemplates, null);
    }

    /**
     * Builds a dashboard bean with optional explicit templates and a supplier for per-query indicator handlers.
     *
     * @param loggedInInfo LoggedInInfo the active user context
     * @param dashboardEntity Dashboard the dashboard entity to convert
     * @param indicatorTemplates List&lt;IndicatorTemplate&gt; optional template list overriding entity indicators
     * @param indicatorQueryHandlerSupplier Supplier&lt;IndicatorQueryHandler&gt; supplier for prototype query handlers, or {@code null}
     */
    public DashboardBeanFactory(LoggedInInfo loggedInInfo, Dashboard dashboardEntity,
                                List<IndicatorTemplate> indicatorTemplates,
                                Supplier<IndicatorQueryHandler> indicatorQueryHandlerSupplier) {
        this.indicatorQueryHandlerSupplier = indicatorQueryHandlerSupplier;

        logger.info("Building Dashboard: " + dashboardEntity.getName());

        setDashboardEntity(dashboardEntity);

        if (indicatorTemplates == null) {
            indicatorTemplates = dashboardEntity.getIndicators();
        }

        setIndicatorTemplates(indicatorTemplates);
        setDashboardBean(new DashboardBean());
        setPanelBeans(getDashboardBean(), getIndicatorTemplates());
        getDashboardBean().setLastChecked(new Date(System.currentTimeMillis()));
    }

    public DashboardBean getDashboardBean() {
        return dashboardBean;
    }

    // FindSecBugs BEAN_PROPERTY_INJECTION: Spring BeanUtils.copyProperties copies fixed JavaBean
    // descriptors between known CARLOS types; no user-controlled property name reaches the sink.
    @SuppressFBWarnings(value = "BEAN_PROPERTY_INJECTION",
            justification = "Spring BeanUtils.copyProperties copies fixed JavaBean descriptors between " +
                    "known CARLOS types; no user-controlled property name reaches the sink")
    private void setDashboardBean(DashboardBean dashboardBean) {
        try {
            // copy matching properties from Bean to Bean
            BeanUtils.copyProperties(getDashboardEntity(), dashboardBean);
        } catch (Exception e) {
            logger.error("Error", e);
        }

        this.dashboardBean = dashboardBean;
    }

    private List<IndicatorTemplate> getIndicatorTemplates() {
        return indicatorTemplates;
    }

    private void setIndicatorTemplates(List<IndicatorTemplate> indicatorTemplates) {
        this.indicatorTemplates = indicatorTemplates;
    }

    private Dashboard getDashboardEntity() {
        return dashboardEntity;
    }

    /**
     * This method passes the IndicatorTemplates to the IndicatorPanelBeanFactory.
     * The IndicatorPanelBeanFactory returns a sorted list of IndicatorPanelBeans that are set into
     * the DashboardBean.
     */
    private void setPanelBeans(DashboardBean dashboardBean, List<IndicatorTemplate> indicatorTemplates) {
        if (indicatorTemplates != null && !indicatorTemplates.isEmpty()) {
            PanelBeanFactory panelBeanFactory = new PanelBeanFactory(indicatorTemplates, indicatorQueryHandlerSupplier);
            List<PanelBean> panelBeans = panelBeanFactory.getPanelBeans();
            dashboardBean.setPanelBeans(panelBeans);
        } else {
            logger.warn("There are no Indicator Templates for this Dashboard. Dashboard id [" + dashboardBean.getId() + "]");
        }
    }

    private void setDashboardEntity(Dashboard dashboardEntity) {
        this.dashboardEntity = dashboardEntity;
    }

}
