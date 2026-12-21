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
package io.github.carlos_emr.carlos.appointment.search;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.appointment.search.filters.FutureApptFilter;
import io.github.carlos_emr.carlos.appointment.search.filters.OpenAccessFilter;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

public class FilterDefinition {
    private static Logger logger = MiscUtils.getLogger();

    String filterClassName = null;
    Map<String, String> params = new HashMap<String, String>();


    public String getFilterClassName() {
        return filterClassName;
    }

    public void setFilterClassName(String filterClassName) {
        this.filterClassName = filterClassName;
    }

    public Map<String, String> getParams() {
        return params;
    }

    public void setParams(Map<String, String> params) {
        this.params = params;
    }

    /** Provider filters override the clinic's entire list, in both search and confirmation. */
    public static List<FilterDefinition> effectiveFor(SearchConfig clinic, Provider provider) {
        List<FilterDefinition> filters = provider.getFilter();
        return filters == null || filters.isEmpty() ? clinic.getFilter() : filters;
    }

    /** Re-evaluate moving time windows while the provider lock is held. */
    public static boolean allowsConfirmation(SearchConfig clinic, Provider provider, TimeSlot slot) {
        List<FilterDefinition> filters = effectiveFor(clinic, provider);
        if (filters == null) return true;
        for (FilterDefinition definition : filters) {
            var filter = FilterRegistry.create(definition.getFilterClassName());
            Map<String, String> options = definition.getParams();
            if (filter instanceof FutureApptFilter future && !slot.getAvailableApptTime().after(future.cutoff(options))) {
                return false;
            }
            if (filter instanceof OpenAccessFilter open
                    && !open.isAllowedTime(slot.getCode(), slot.getAvailableApptTime(), options)) {
                return false;
            }
        }
        return true;
    }

    public static FilterDefinition fromXml(Node node) {
        FilterDefinition filterDefinition = new FilterDefinition();
        filterDefinition.setFilterClassName(node.getTextContent());
        logger.debug("FilterDefinition " + filterDefinition.getFilterClassName());

        NamedNodeMap attributes = node.getAttributes();

        if (attributes != null) {
            filterDefinition.params = new HashMap<String, String>();
            for (int i = 0; i < attributes.getLength(); i++) {
                filterDefinition.params.put(attributes.item(i).getNodeName(), attributes.item(i).getNodeValue());
                logger.debug(filterDefinition.getFilterClassName() + "--" + attributes.item(i).getNodeName() + "--" + attributes.item(i).getNodeValue());
            }
        }
        return filterDefinition;
    }

}
