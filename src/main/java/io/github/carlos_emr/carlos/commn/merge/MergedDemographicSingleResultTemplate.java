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

public abstract class MergedDemographicSingleResultTemplate<T> extends AbstractTemplate {

    /**
     * Creates a single-result merged demographic template backed by the supplied demographic DAO.
     *
     * @param demographicDao DemographicDao used to resolve merged demographic IDs
     */
    protected MergedDemographicSingleResultTemplate(DemographicDao demographicDao) {
        super(demographicDao);
    }

    protected abstract T findById(Integer demographic_no);

    public T findMerged(Integer demographic_no, T result) {
        // result is available in the parent - just return that
        if (result != null) return result;
        List<Integer> mergedIds = getMergedIds(demographic_no);
        if (mergedIds.isEmpty()) return result;
        for (Integer mergedId : mergedIds) {
            result = findById(mergedId);
            if (result != null) return result;
        }
        return result;
    }

}
