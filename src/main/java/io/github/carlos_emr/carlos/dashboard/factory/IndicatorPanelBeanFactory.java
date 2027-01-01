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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.function.Supplier;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.dashboard.display.beans.IndicatorBean;
import io.github.carlos_emr.carlos.dashboard.display.beans.IndicatorPanelBean;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorQueryHandler;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorTemplateXML;
import io.github.carlos_emr.carlos.managers.DashboardManagerImpl;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Builds the Panels that hold the Indicators by sub-category.
 */
public class IndicatorPanelBeanFactory {

    private static Logger logger = MiscUtils.getLogger();

    private String category;
    private List<IndicatorTemplateXML> indicatorTemplateXMLList;
    private List<IndicatorPanelBean> indicatorPanelBeans;
    private HashSet<String> subcategories;
    private final Supplier<IndicatorQueryHandler> indicatorQueryHandlerSupplier;

    public IndicatorPanelBeanFactory(String category, List<IndicatorTemplateXML> indicatorTemplateXMLList) {
        this(category, indicatorTemplateXMLList, null);
    }

    /**
     * Builds indicator panels for a category, using the supplier to obtain fresh per-query handlers when needed.
     *
     * @param category String the panel category
     * @param indicatorTemplateXMLList List&lt;IndicatorTemplateXML&gt; parsed templates to group into panels
     * @param indicatorQueryHandlerSupplier Supplier&lt;IndicatorQueryHandler&gt; supplier for prototype query handlers, or {@code null} in multi-threaded mode
     */
    public IndicatorPanelBeanFactory(String category, List<IndicatorTemplateXML> indicatorTemplateXMLList,
                                     Supplier<IndicatorQueryHandler> indicatorQueryHandlerSupplier) {
        this.indicatorQueryHandlerSupplier = indicatorQueryHandlerSupplier;

        logger.info("Building Indicator Panels for category " + category);

        setCategory(category);
        setIndicatorTemplateXMLList(indicatorTemplateXMLList);
        setSubcategories(new HashSet<String>());
        setIndicatorPanelBeans(new ArrayList<IndicatorPanelBean>());
    }

    public String getCategory() {
        if (category == null) {
            return "";
        }
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public List<IndicatorTemplateXML> getIndicatorTemplateXMLList() {
        return indicatorTemplateXMLList;
    }

    public void setIndicatorTemplateXMLList(List<IndicatorTemplateXML> indicatorTemplateXMLList) {
        this.indicatorTemplateXMLList = indicatorTemplateXMLList;
    }

    public List<IndicatorPanelBean> getIndicatorPanelBeans() {
        return indicatorPanelBeans;
    }

    private void setIndicatorPanelBeans(List<IndicatorPanelBean> indicatorPanelBeans) {

        if (getSubcategories() == null) {

            logger.warn("No Indicator Templates found");
            indicatorPanelBeans.clear();
            indicatorPanelBeans = null;

        } else {

            Iterator<String> it = getSubcategories().iterator();
            while (it.hasNext()) {

                IndicatorPanelBean indicatorPanelBean = null;
                String subcategory = it.next();

                if (subcategory == null) {
                    subcategory = "";
                }

                if (DashboardManagerImpl.MULTI_THREAD_ON) {
                    // Multi-threaded method
                    indicatorPanelBean = createIndicatorPanelsWithIndicatorIds(subcategory);
                } else {
                    // Single-threaded method
                    indicatorPanelBean = createIndicatorPanelWithIndicatorBeans(subcategory);
                }

                if (indicatorPanelBean != null) {
                    indicatorPanelBeans.add(indicatorPanelBean);
                }
            }
        }

        this.indicatorPanelBeans = indicatorPanelBeans;
    }

    public HashSet<String> getSubcategories() {
        return subcategories;
    }

    /**
     * Extract the sub-categories from the Indicator Template list.
     */
    private void setSubcategories(HashSet<String> subcategories) {

        if (getIndicatorTemplateXMLList() != null && !getIndicatorTemplateXMLList().isEmpty()) {
            for (IndicatorTemplateXML indicatorTemplateXML : getIndicatorTemplateXMLList()) {
                String subcategory = indicatorTemplateXML.getSubCategory();
                subcategories.add(subcategory);
            }
        } else {
            logger.warn("No Indicator Beans were found");
            subcategories = null;
        }

        this.subcategories = subcategories;
    }

    // helpers

    /**
     * Method with a multi-threaded approach. Rather than getting all the Indicator Beans
     * and queries in a single batch, this method will only return the Indicator ids available
     * to this panel.  Then it will be up to the loading servlet to request the Indicator Bean
     * as the Indicator id is processed.
     * <p>
     * If a template matches both the category and sub-category then create an
     * indicator based on the data from the match.
     * Many Indicators can be assigned to each sub-category parameter
     */
    private IndicatorPanelBean createIndicatorPanelsWithIndicatorIds(String subcategory) {

        IndicatorPanelBean indicatorPanelBean = null;
        List<Integer> indicatorIdList = null;

        // add the indicator beans to the indicator panel bean based on sub-category
        // matches within the previously provided category.
        for (IndicatorTemplateXML indicatorTemplateXML : getIndicatorTemplateXMLList()) {

            if (getCategory().equals(indicatorTemplateXML.getCategory()) &&
                    subcategory.equals(indicatorTemplateXML.getSubCategory())) {

                if (indicatorIdList == null) {
                    indicatorIdList = new ArrayList<Integer>();
                }

                indicatorIdList.add(indicatorTemplateXML.getId());

                if (indicatorPanelBean == null) {
                    indicatorPanelBean = new IndicatorPanelBean();
                    indicatorPanelBean.setCategory(subcategory);
                }
            }

        }

        if (indicatorPanelBean != null) {
            indicatorPanelBean.setIndicatorIdList(indicatorIdList);
        }

        return indicatorPanelBean;
    }

    /**
     * Method with a single-threaded approach.  This method will get all the Indicators and run all
     * the queries in a single batch.  This method will cause the Dashboard to appear blank
     * until all the queries are completed.
     * <p>
     * If a template matches both the category and sub-category then create an
     * indicator based on the data from the match.
     * Many Indicators can be assigned to each sub-category parameter
     */
    private IndicatorPanelBean createIndicatorPanelWithIndicatorBeans(String subcategory) {

        IndicatorPanelBean indicatorPanelBean = null;
        List<IndicatorBean> indicatorBeans = null;

        // add the indicator beans to the indicator panel bean based on sub-category
        // matches within the previously provided category.
        for (IndicatorTemplateXML indicatorTemplateXML : getIndicatorTemplateXMLList()) {

            if (getCategory().equals(indicatorTemplateXML.getCategory()) &&
                    subcategory.equals(indicatorTemplateXML.getSubCategory())) {

                if (indicatorBeans == null) {
                    indicatorBeans = new ArrayList<IndicatorBean>();
                }

                if (indicatorQueryHandlerSupplier == null) {
                    throw new IllegalStateException("IndicatorQueryHandler supplier is required to build indicator beans");
                }
                IndicatorBeanFactory indicatorBeanFactory = new IndicatorBeanFactory(
                        indicatorTemplateXML, indicatorQueryHandlerSupplier.get());
                indicatorBeans.add(indicatorBeanFactory.getIndicatorBean());

                if (indicatorPanelBean == null) {
                    indicatorPanelBean = new IndicatorPanelBean();
                    indicatorPanelBean.setCategory(subcategory);
                }
            }

        }

        if (indicatorPanelBean != null) {
            indicatorPanelBean.setIndicatorBeans(indicatorBeans);
        }

        return indicatorPanelBean;
    }

}