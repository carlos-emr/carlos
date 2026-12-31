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
import java.util.Map;

import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.prevention.dto.PreventionListItemDTO;

public interface PreventionDao extends AbstractDao<Prevention>, CdsExportPatientTableReadDao, CdsExportPreventionDataReadDao {
    @Override java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns();

    /**
     * CDS export restriction metadata only: prevention id to program for each of the patient's
     * prevention rows restricted to a program. No prevention type, date or value is read.
     */
    java.util.SortedMap<Integer, Integer> readCdsExportProgramRestrictions(int patient);

    /** Loads a prevention and its complete extension list for detached clinical conversion. */
    Prevention findWithExtensions(Integer id);

    List<Prevention> findByDemographicId(Integer demographicId);

    List<Prevention> findByUpdateDate(Date updatedAfterThisDateExclusive, int itemsToReturn);

    /** Reads a batch strictly after a timestamp and unique row ID, in that order. */
    List<Prevention> findByUpdateDateAndId(Date after, int afterId, int limit);

    List<Prevention> findByDemographicIdAfterDatetime(Integer demographicId, Date dateTime);

    List<Prevention> findByDemographicIdAfterDatetimeExclusive(Integer demographicId, Date dateTime);

    List<Prevention> findByProviderDemographicLastUpdateDate(String providerNo, Integer demographicId, Date updatedAfterThisDateExclusive, int itemsToReturn);

    List<Integer> findNonDeletedIdsByDemographic(Integer demographicId);

    List<Prevention> findNotDeletedByDemographicId(Integer demographicId);

    List<Prevention> findByTypeAndDate(String preventionType, Date startDate, Date endDate);

    List<Prevention> findByTypeAndDemoNo(String preventionType, Integer demoNo);

    List<Prevention> findActiveByDemoId(Integer demoId);

    /**
     * Active records and extensions keyed by each requested patient, including empty histories.
     * The merged reader follows the same links as findActiveByDemoId without changing stored IDs.
     */
    Map<Integer, List<Prevention>> findActiveByDemoIds(List<Integer> demoIds);

    List<Prevention> findUniqueByDemographicId(Integer demographicId);

    /** True if this patient's non-deleted imported history has uncertain timing.
     * A null demographic returns false; population SQL never gates unrelated charts. */
    boolean hasUncertainPreventionDates(Integer demographicId);

    /**
     * Returns lightweight prevention DTOs for a demographic, bypassing the
     * PreventionExt collection load. Uses JPQL constructor expression projection.
     *
     * @param demographicId Integer the patient demographic number
     * @return List of PreventionListItemDTO for the patient's immunizations
     * @since 2026-04-11
     */
    List<PreventionListItemDTO> findPreventionDTOsByDemographicId(Integer demographicId);

    /**
     * Reads a record as it is stored at this moment and locks it until the transaction ends.
     *
     * @return {@code null} if there is none
     */
    Prevention findForUpdate(Integer id);
}
