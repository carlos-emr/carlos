/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.allergy.dto.AllergyListItemDTO;
import io.github.carlos_emr.carlos.commn.model.Allergy;

public interface AllergyDao extends AbstractDao<Allergy>, CdsExportPatientTableReadDao {

    public List<Allergy> findAllergies(Integer demographic_no);

    public List<Allergy> findActiveAllergies(Integer demographic_no);

    public List<Allergy> findActiveAllergiesOrderByDescription(Integer demographic_no);

    public List<Allergy> findByDemographicIdUpdatedAfterDate(Integer demographicId, Date updatedAfterThisDate);

    public List<Integer> findDemographicIdsUpdatedAfterDate(Date updatedAfterThisDate);

    public List<Allergy> findByUpdateDate(Date updatedAfterThisDateInclusive, int itemsToReturn);

    /** Reads a batch strictly after a timestamp and unique row ID, in that order. */
    List<Allergy> findByUpdateDateAndId(Date after, int afterId, int limit);

    public List<Allergy> findByProviderDemographicLastUpdateDate(String providerNo, Integer demographicId,
                                                                 Date updatedAfterThisDateExclusive, int itemsToReturn);

    public List<Allergy> findAllCustomAllergiesWithNullNonDrugFlag(int start, int limit);

    /**
     * Returns lightweight allergy DTOs for a demographic (14 fields vs 91).
     *
     * @param demographicNo Integer the patient demographic number
     * @return List of AllergyListItemDTO
     * @since 2026-04-11
     */
    public List<AllergyListItemDTO> findAllergyDTOsByDemographicNo(Integer demographicNo);

    /**
     * Archives one allergy of one patient only if it is still active, as a single conditional
     * UPDATE. Two requests amending the same allergy race on this row: the database serializes
     * them, so exactly one sees it active and archives it, and the other is told nothing changed.
     * Must run inside the caller's transaction so the archive and the replacement commit together.
     *
     * @param allergyId the allergy to archive
     * @param demographicNo the patient the allergy must belong to
     * @return the number of rows archived: 1, or 0 when the allergy is missing, belongs to another
     *         patient, or was already archived
     * @since 2026-10-08
     */
    public int archiveIfActive(Integer allergyId, Integer demographicNo);

    /**
     * Puts one archived allergy of one patient back on the active list, as a single conditional UPDATE of
     * its status. No other column than the date of the last update changes.
     *
     * @return the number of rows changed: 1, or 0 when the allergy is missing, belongs to another patient,
     *         or is active already
     */
    int activateIfArchived(Integer allergyId, Integer demographicNo);
}
