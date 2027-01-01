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

import java.util.List;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.beans.BeanUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.IndicatorTemplate;
import io.github.carlos_emr.carlos.dashboard.display.beans.DrilldownBean;
import io.github.carlos_emr.carlos.dashboard.handler.DrilldownQueryHandler;
import io.github.carlos_emr.carlos.dashboard.handler.ExcludeDemographicHandler;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorTemplateHandler;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorTemplateXML;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

public class DrilldownBeanFactory {

    private static Logger logger = MiscUtils.getLogger();
    private IndicatorTemplate indicatorTemplate;
    private IndicatorTemplateXML indicatorTemplateXML;
    private IndicatorTemplateHandler indicatorTemplateHandler;
    private DrilldownBean drilldownBean;
    private final DrilldownQueryHandler drilldownQueryHandler;

    /**
     * Builds a drilldown bean for an indicator without an explicit provider or metric label override.
     *
     * @param loggedInInfo LoggedInInfo the active user context
     * @param indicatorTemplate IndicatorTemplate the template entity to evaluate
     * @param drilldownQueryHandler DrilldownQueryHandler prototype query handler for this request
     * @param excludeDemographicHandler ExcludeDemographicHandler handler for resolving excluded patients
     */
    public DrilldownBeanFactory(LoggedInInfo loggedInInfo, IndicatorTemplate indicatorTemplate,
                                DrilldownQueryHandler drilldownQueryHandler,
                                ExcludeDemographicHandler excludeDemographicHandler) {
        this(loggedInInfo, indicatorTemplate, null, null, drilldownQueryHandler, excludeDemographicHandler);
    }

    /**
     * Builds a drilldown bean for an indicator with optional provider and shared metric label overrides.
     *
     * @param loggedInInfo LoggedInInfo the active user context
     * @param indicatorTemplate IndicatorTemplate the template entity to evaluate
     * @param providerNo String optional provider override, or {@code null}
     * @param metricLabel String optional shared metric label, or {@code null}
     * @param drilldownQueryHandler DrilldownQueryHandler prototype query handler for this request
     * @param excludeDemographicHandler ExcludeDemographicHandler handler for resolving excluded patients
     */
    public DrilldownBeanFactory(LoggedInInfo loggedInInfo, IndicatorTemplate indicatorTemplate,
                                String providerNo, String metricLabel,
                                DrilldownQueryHandler drilldownQueryHandler,
                                ExcludeDemographicHandler excludeDemographicHandler) {
        this.drilldownQueryHandler = drilldownQueryHandler;

        logger.info("Building Drilldown Bean for Indicator ID: " + indicatorTemplate.getId());

        setIndicatorTemplate(indicatorTemplate);
        String indicatorTemplateXML = getIndicatorTemplate().getTemplate();
        setIndicatorTemplateHandler(new IndicatorTemplateHandler(loggedInInfo, indicatorTemplateXML.getBytes(), excludeDemographicHandler));
        IndicatorTemplateXML indicatorTemplateXmlObj = getIndicatorTemplateHandler().getIndicatorTemplateXML();
        indicatorTemplateXmlObj.setProviderNo(providerNo);
        indicatorTemplateXmlObj.setSharedMetricLabel(metricLabel);
        setIndicatorTemplateXML(indicatorTemplateXmlObj);

        drilldownQueryHandler.setLoggedInInfo(loggedInInfo);
        drilldownQueryHandler.setParameters(getIndicatorTemplateXML().getDrilldownParameters(metricLabel));
        drilldownQueryHandler.setColumns(getIndicatorTemplateXML().getDrilldownDisplayColumns());
        drilldownQueryHandler.setRanges(getIndicatorTemplateXML().getDrilldownRanges());
        drilldownQueryHandler.setActions(getIndicatorTemplateXML().getDrilldownActions());

        setDrilldownBean(new DrilldownBean());
    }

    public IndicatorTemplate getIndicatorTemplate() {
        return indicatorTemplate;
    }

    private void setIndicatorTemplate(IndicatorTemplate indicatorTemplate) {
        this.indicatorTemplate = indicatorTemplate;
    }

    public IndicatorTemplateXML getIndicatorTemplateXML() {
        return indicatorTemplateXML;
    }

    private void setIndicatorTemplateXML(IndicatorTemplateXML indicatorTemplateXML) {
        this.indicatorTemplateXML = indicatorTemplateXML;
    }

    public IndicatorTemplateHandler getIndicatorTemplateHandler() {
        return indicatorTemplateHandler;
    }

    private void setIndicatorTemplateHandler(IndicatorTemplateHandler indicatorTemplateHandler) {
        this.indicatorTemplateHandler = indicatorTemplateHandler;
    }

    public DrilldownQueryHandler getDrilldownQueryHandler() {
        return drilldownQueryHandler;
    }

    public DrilldownBean getDrilldownBean() {
        return drilldownBean;
    }

    // FindSecBugs BEAN_PROPERTY_INJECTION: Spring BeanUtils.copyProperties copies fixed JavaBean
    // descriptors between known CARLOS types; no user-controlled property name reaches the sink.
    @SuppressFBWarnings(value = "BEAN_PROPERTY_INJECTION",
            justification = "Spring BeanUtils.copyProperties copies fixed JavaBean descriptors between " +
                    "known CARLOS types; no user-controlled property name reaches the sink")
    private void setDrilldownBean(DrilldownBean drilldownBean) {
        // copy what is available in the entity bean
        try {
            BeanUtils.copyProperties(getIndicatorTemplate(), drilldownBean);
        } catch (Exception e) {
            logger.error("Error while copying IndicatorTemplate entity id " + getIndicatorTemplate().getId(), e);
        }

        List<?> queryResultList = null;

        if (getDrilldownQueryHandler() != null) {
            getDrilldownQueryHandler().setQuery(getIndicatorTemplateXML().getDrilldownQuery());
            queryResultList = getDrilldownQueryHandler().execute();
        }

        if (queryResultList != null) {

            drilldownBean.setQueryResult(queryResultList);
            drilldownBean.setQueryString(getDrilldownQueryHandler().getQuery());
            drilldownBean.setDisplayColumns(getDrilldownQueryHandler().getColumns());
            drilldownBean.setParameters(getDrilldownQueryHandler().getParameters());
            drilldownBean.setRanges(getDrilldownQueryHandler().getRanges());
            drilldownBean.setActions(getDrilldownQueryHandler().getActions());
            drilldownBean.setTable(getDrilldownQueryHandler().getTable());

        } else {
            logger.warn(" The query results and-or the Indicator Query handler were null for Drilldown Indicator ID: "
                    + drilldownBean.getId() + " Was this expected?");
        }

        this.drilldownBean = drilldownBean;
    }

}
