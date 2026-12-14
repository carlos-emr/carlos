/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.DemographicMerged;

public interface DemographicMergedDao extends AbstractDao<DemographicMerged>, CdsExportPatientTableReadDao {

    public List<DemographicMerged> findCurrentByMergedTo(int demographicNo);

    public List<DemographicMerged> findCurrentByDemographicNo(int demographicNo);

    /**
     * Finds all active ({@code deleted = 0}) merge rows for the supplied child demographic numbers.
     *
     * @param demographicNos Collection of child demographic numbers
     * @return List of active {@link DemographicMerged} rows
     */
    List<DemographicMerged> findCurrentByDemographicNos(java.util.Collection<Integer> demographicNos);

    public List<DemographicMerged> findByDemographicNo(int demographicNo);

    /** Current links only; historical lookup remains available to existing consumers. */
    default List<DemographicMerged> findActiveByParentAndChildIds(Integer parentId, Integer childId) {
        return findByParentAndChildIds(parentId, childId).stream().filter(link -> link.getDeleted() == 0).toList();
    }

    public List<DemographicMerged> findByParentAndChildIds(Integer parentId, Integer childId);

    /**
     * CDS export grouping read: every active link ({@code deleted} 0) whose either chart is one of
     * {@code charts} (1 to 500 distinct positive chart numbers), in {@code id} order. The caller
     * owns the read-only snapshot and the current authorization; whether each chart exists is
     * read separately.
     */
    List<io.github.carlos_emr.carlos.commn.dto.CdsExportMergeLinkRowDto> findCdsExportActiveMergeLinks(
            List<Integer> charts);
    /** Active child records only, matching findCurrentByDemographicNo for each distinct ID. */
    default java.util.Set<Integer> findCurrentMergedIds(java.util.Set<Integer> patients) {
        java.util.Set<Integer> result = new java.util.HashSet<>();
        for (int id : patients) {
            if (!findCurrentByDemographicNo(id).isEmpty()) result.add(id);
        }
        return result;
    }

}
