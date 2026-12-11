/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.prevention.dto.PreventionListItemDTO;

public interface PreventionDao extends AbstractDao<Prevention>, CdsExportPatientTableReadDao, CdsExportPreventionDataReadDao {
    @Override java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns();

    /**
     * CDS export restriction metadata only: prevention id to program for each of the patient's
     * prevention rows restricted to a program. No prevention type, date or value is read.
     */
    java.util.SortedMap<Integer, Integer> readCdsExportProgramRestrictions(int patient);
    List<Prevention> findByDemographicId(Integer demographicId);

    List<Prevention> findByUpdateDate(Date updatedAfterThisDateExclusive, int itemsToReturn);

    /** Reads a batch strictly after a timestamp and unique row ID, in that order. */
    List<Prevention> findByUpdateDateAndId(Date after, int afterId, int limit);

    List<Prevention> findByDemographicIdAfterDatetime(Integer demographicId, Date dateTime);

    List<Prevention> findByDemographicIdAfterDatetimeExclusive(Integer demographicId, Date dateTime);

    List<Integer> findDemographicIdsAfterDatetime(Date dateTime);

    List<Prevention> findByProviderDemographicLastUpdateDate(String providerNo, Integer demographicId, Date updatedAfterThisDateExclusive, int itemsToReturn);

    List<Prevention> findNotDeletedByDemographicIdAfterDatetime(Integer demographicId, Date dateTime);

    List<Integer> findNonDeletedIdsByDemographic(Integer demographicId);

    List<Prevention> findNotDeletedByDemographicId(Integer demographicId);

    List<Prevention> findByTypeAndDate(String preventionType, Date startDate, Date endDate);

    List<Prevention> findByTypeAndDemoNo(String preventionType, Integer demoNo);

    List<Prevention> findActiveByDemoId(Integer demoId);

    /**
     * Returns the most recent non-deleted prevention of each type for a demographic, newest
     * first, with the lazy {@code preventionExts} collection initialized before the DAO
     * transaction ends. Callers such as the immunization REST endpoint and the FHIR
     * Immunization mapper receive these entities detached and call
     * {@code Prevention#setPreventionExtendedProperties()}, which iterates that collection.
     *
     * @param demographicId Integer the patient demographic number
     * @return List of Prevention entities safe to use for extension lookups after detachment
     */
    List<Prevention> findUniqueByDemographicId(Integer demographicId);

    /** True if this patient's non-deleted imported history has uncertain timing.
     * A null demographic returns false; population SQL never gates unrelated charts. */
    boolean hasUncertainPreventionDates(Integer demographicId);

    List<Integer> findNewPreventionsSinceDemoKey(String keyName);

    /**
     * Returns lightweight prevention DTOs for a demographic without materializing
     * Prevention entities or their lazy PreventionExt collection. Uses JPQL constructor
     * expression projection.
     *
     * @param demographicId Integer the patient demographic number
     * @return List of PreventionListItemDTO for the patient's immunizations
     * @since 2026-04-11
     */
    List<PreventionListItemDTO> findPreventionDTOsByDemographicId(Integer demographicId);
}
