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
 * Modifications by CARLOS Contributors, 2026: rewritten from SearchDemographicAutoComplete2Action.java.
 */

package io.github.carlos_emr.carlos.commn.web;

import org.apache.commons.lang3.ObjectUtils;

import io.github.carlos_emr.carlos.demographic.service.PatientSearchLoader;

/**
 * What a search field sends for a patient. The pages use four names for the words, and the first of them that is there
 * counts.
 *
 * @param jqueryJSON {@code true} for the bare list that a jQuery UI field expects, instead of {@code {"results": …}}
 */
public record PatientSearchForm(String demographicKeyword, String query, String name, String term, String searchType,
                                String activeOnly, String outofdomain, String jqueryJSON, String includeChartNo) {

    String words() {
        return ObjectUtils.firstNonNull(demographicKeyword, query, name, term);
    }

    boolean bareList() {
        return "true".equalsIgnoreCase(jqueryJSON);
    }

    boolean withChartNumber() {
        return bareList() && "true".equals(includeChartNo);
    }

    PatientSearchLoader.Search search() {
        return new PatientSearchLoader.Search(words(), searchType, "true".equalsIgnoreCase(activeOnly), "true".equals(outofdomain));
    }
}
