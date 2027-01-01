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
package io.github.carlos_emr.carlos.commn.merge;

import java.util.List;
import java.util.Objects;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;

/**
 * Base template class encapsulating commons functionality used by extending template components.
 */
public abstract class AbstractTemplate {

    private final DemographicDao demographicDao;

    /**
     * Creates a template backed by the supplied demographic DAO.
     *
     * @param demographicDao DemographicDao used to resolve merged demographic IDs
     */
    protected AbstractTemplate(DemographicDao demographicDao) {
        this.demographicDao = Objects.requireNonNull(demographicDao, "DemographicDao is required");
    }

    /**
     * Loads all merged ids for the specified demographic number
     *
     * @param demographic_no Demographic number to fetch the merged ids for.
     * @return Returns the list of demographic IDs of the records merged to the
     * master record (specified by demographic_no parameter).
     */
    protected List<Integer> getMergedIds(Integer demographic_no) {
        List<Integer> mergedIds = demographicDao.getMergedDemographics(demographic_no);
        return mergedIds;
    }

}
