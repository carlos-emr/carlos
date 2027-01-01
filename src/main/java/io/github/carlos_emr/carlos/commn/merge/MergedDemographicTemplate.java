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

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;

/**
 * Implementation of template method pattern for carrying out commons merged demographic lookups.
 *
 * @param <T> Base class to be looked up
 */
public abstract class MergedDemographicTemplate<T> extends AbstractTemplate {

    /**
     * Creates a merged demographic template backed by the supplied demographic DAO.
     *
     * @param demographicDao DemographicDao used to resolve merged demographic IDs
     */
    protected MergedDemographicTemplate(DemographicDao demographicDao) {
        super(demographicDao);
    }

    /**
     * Searches content by demographic ID. This method must invoke the original implementation of the
     * method (usually prefixed with <code>WrappingClass.super.</code>).
     *
     * @param demographic_no Demographic id to lookup data for
     * @return Returns the list of required entries for the demographic id
     */
    protected abstract List<T> findById(Integer demographic_no);

    /**
     * Searches and adds content of the merged records to the result set of the parent record.
     *
     * @param demographic_no Parent demographic id
     * @param result         Non-null result set for the parent demographic id
     * @return Returns the result set containing records for the child (merged) records
     */
    public List<T> findMerged(Integer demographic_no, List<T> result) {
        List<Integer> mergedIds = getMergedIds(demographic_no);
        if (mergedIds.isEmpty()) return result;
        for (Integer mergedId : mergedIds)
            result.addAll(findById(mergedId));
        return result;
    }

}
