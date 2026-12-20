/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.DemographicContact;

public interface DemographicContactDao extends AbstractDao<DemographicContact>, CdsExportPatientTableReadDao {

    /** Locks the association whose patient endpoints are about to be authorized for a write. */
    DemographicContact findForUpdate(int associationId);

    public List<DemographicContact> findByDemographicNo(int demographicNo);

    public List<DemographicContact> findActiveByDemographicNo(int demographicNo);

    public List<DemographicContact> findByDemographicNoAndCategory(int demographicNo, String category);

    public List<DemographicContact> find(int demographicNo, int contactId);

    /**
     * Finds non-deleted personal patient associations, excluding other ID namespaces.
     * Inactive rows are included: resaving a relationship must neither duplicate
     * an existing inactive reverse row nor reactivate it implicitly.
     *
     * @param demographicNo patient owning the association
     * @param contactId related patient's identifier
     * @return matching patient associations, including inactive rows
     */
    List<DemographicContact> findPersonalPatientLinks(int demographicNo, int contactId);

    public List<DemographicContact> findAllByContactIdAndCategoryAndType(int contactId, String category, int type);

    public List<DemographicContact> findAllByDemographicNoAndCategoryAndType(int demographicNo, String category,
                                                                             int type);

    public List<DemographicContact> findSDMByDemographicNo(int demographicNo);

    /** Update only the role of an existing professional association, preserving patient decisions. */
    void updateTeamRole(int id, int patient, String contactId, int type, String role);
}
