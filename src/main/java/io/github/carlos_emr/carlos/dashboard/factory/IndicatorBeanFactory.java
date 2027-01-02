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

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.dashboard.display.beans.GraphPlot;
import io.github.carlos_emr.carlos.dashboard.display.beans.IndicatorBean;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorQueryHandler;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorTemplateXML;
import io.github.carlos_emr.carlos.dashboard.query.Parameter;
import io.github.carlos_emr.carlos.dashboard.query.RangeInterface;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Builds IndicatorBeans with executed query results
 * Also returns a IndicatorBeans grouped by Indicator sub-category by Indicator category
 */

public class IndicatorBeanFactory {

    private static Logger logger = MiscUtils.getLogger();
    private final IndicatorQueryHandler indicatorQueryHandler;

    private IndicatorTemplateXML indicatorTemplateXML;
    private IndicatorBean indicatorBean;
    private List<Parameter> parameters;
    private List<RangeInterface> ranges;
    private String indicatorQuery;

    /**
     * Builds an indicator bean from the parsed template XML using the supplied per-request query handler.
     *
     * @param indicatorTemplateXML IndicatorTemplateXML the parsed indicator template
     * @param indicatorQueryHandler IndicatorQueryHandler prototype query handler for this request
     */
    public IndicatorBeanFactory(IndicatorTemplateXML indicatorTemplateXML,
                                IndicatorQueryHandler indicatorQueryHandler) {
        this.indicatorQueryHandler = indicatorQueryHandler;

        logger.info("Thread " + Thread.currentThread().getName() + "[" + Thread.currentThread().getId()
                + "] Building Indicator ID: " + indicatorTemplateXML.getId() + " - " + indicatorTemplateXML.getName());

        setIndicatorTemplateXML(indicatorTemplateXML);

        this.parameters = getIndicatorTemplateXML().getIndicatorParameters();
        this.ranges = getIndicatorTemplateXML().getIndicatorRanges();

        setIndicatorQuery(getIndicatorTemplateXML().getIndicatorQuery());
        setIndicatorBean(new IndicatorBean());
    }

    public IndicatorTemplateXML getIndicatorTemplateXML() {
        return indicatorTemplateXML;
    }

    private void setIndicatorTemplateXML(IndicatorTemplateXML indicatorTemplateXML) {
        this.indicatorTemplateXML = indicatorTemplateXML;
    }

    public IndicatorBean getIndicatorBean() {
        return indicatorBean;
    }

    public IndicatorQueryHandler getIndicatorQueryHandler() {
        return indicatorQueryHandler;
    }

    public String getIndicatorQuery() {
        return indicatorQuery;
    }

    private void setIndicatorQuery(final String indicatorQuery) {
        getIndicatorQueryHandler().setParameters(this.parameters);
        getIndicatorQueryHandler().setRanges(this.ranges);
        getIndicatorQueryHandler().setQuery(indicatorQuery);
        this.indicatorQuery = getIndicatorQueryHandler().getQuery();
    }

    private void setIndicatorBean(IndicatorBean indicatorBean) {

        copyToBean(indicatorBean, getIndicatorTemplateXML());

        List<?> queryResultList = getIndicatorQueryHandler().execute();

        if (queryResultList != null) {

            logger.info("Setting Indicator query results for Indicator bean " + indicatorBean.getId());

            indicatorBean.setOriginalJsonPlots(IndicatorQueryHandler.createOriginalGraphPlots(queryResultList));
            List<GraphPlot[]> graphPlots = IndicatorQueryHandler.createGraphPlots(queryResultList);
            indicatorBean.setQueryResult(queryResultList);
            indicatorBean.setQueryString(this.indicatorQuery);
            indicatorBean.setParameters(this.parameters);
            indicatorBean.setRanges(this.ranges);
            indicatorBean.setGraphPlots(graphPlots);
            indicatorBean.setJsonPlots(IndicatorQueryHandler.plotsToJson(graphPlots));
            indicatorBean.setJsonTooltips(IndicatorQueryHandler.plotsToJsonTooltips(graphPlots));
            indicatorBean.setStringArrayPlots(IndicatorQueryHandler.plotsToStringArray(graphPlots));
            indicatorBean.setStringArrayTooltips(IndicatorQueryHandler.plotsToTooltipsStringArray(graphPlots));

            logger.debug("Indicator query results prepared");

        } else {
            logger.warn(" The query results and-or the Indicator Query handler were null for Indicator ID: "
                    + indicatorBean.getId() + " Was this expected?");
        }

        this.indicatorBean = indicatorBean;
    }

    private static void copyToBean(IndicatorBean indicatorBean, IndicatorTemplateXML indicatorTemplateXML) {

        Integer indicatorId = indicatorTemplateXML.getId();

        logger.info("Thread " + Thread.currentThread().getName() + "[" + Thread.currentThread().getId()
                + "] Setting Indicator Bean heading info for ID " + indicatorId);

        indicatorBean.setId(indicatorId);
        indicatorBean.setCategory(indicatorTemplateXML.getCategory());
        indicatorBean.setDefinition(indicatorTemplateXML.getDefinition());
        indicatorBean.setFramework(indicatorTemplateXML.getFramework());
        indicatorBean.setFrameworkVersion(indicatorTemplateXML.getFrameworkVersion());
        indicatorBean.setName(indicatorTemplateXML.getName());
        indicatorBean.setNotes(indicatorTemplateXML.getNotes());
        indicatorBean.setSubCategory(indicatorTemplateXML.getSubCategory());
        indicatorBean.setXmlTemplate(indicatorTemplateXML.getTemplate());

    }

}
