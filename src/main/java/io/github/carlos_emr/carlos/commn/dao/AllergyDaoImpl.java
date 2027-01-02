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

import io.github.carlos_emr.carlos.allergy.dto.AllergyListItemDTO;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.medication.AllergyAlerts;

import jakarta.persistence.Query;
import java.util.Date;
import java.util.List;

public class AllergyDaoImpl extends AbstractDaoImpl<Allergy> implements AllergyDao {
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return CdsExportNativeMetadataReadSupport.read(entityManager, CdsExportNativeMetadataReadSupport.Table.ALLERGIES);
    }


    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.ALLERGIES);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.ALLERGIES, patient);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.ALLERGIES, patient, afterId, limit);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        return CdsExportPatientTableReadSupport.chunk(entityManager, CdsExportPatientTableReadSupport.Plan.ALLERGIES, patient, rowId, column, offset, length);
    }

    public AllergyDaoImpl() {
        super(Allergy.class);
    }

    @Override
    public List<Allergy> findAllergies(Integer demographic_no) {
        String sql = "select x from " + modelClass.getSimpleName()
                + " x where x.demographicNo=?1 order by x.id";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographic_no);

        @SuppressWarnings("unchecked")
        List<Allergy> allergies = query.getResultList();
        allergies.sort(AllergyAlerts.DISPLAY_ORDER);
        return allergies;
    }

    @Override
    public List<Allergy> findActiveAllergies(Integer demographic_no) {
        String sql = "select x from " + modelClass.getSimpleName()
                + " x where x.demographicNo=?1 and x.archived = false order by x.id";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographic_no);

        @SuppressWarnings("unchecked")
        List<Allergy> allergies = query.getResultList();
        allergies.sort(AllergyAlerts.DISPLAY_ORDER);
        return allergies;
    }

    @Override
    public List<Allergy> findActiveAllergiesOrderByDescription(Integer demographic_no) {
        String sql = "select x from " + modelClass.getSimpleName()
                + " x where x.demographicNo=?1 and x.archived = false order by x.description";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographic_no);

        @SuppressWarnings("unchecked")
        List<Allergy> allergies = query.getResultList();
        return allergies;
    }

    @Override
    public List<Allergy> findByDemographicIdUpdatedAfterDate(Integer demographicId, Date updatedAfterThisDate) {
        String sqlCommand = "select x from " + modelClass.getSimpleName()
                + " x where x.demographicNo=?1 and x.lastUpdateDate>?2";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        query.setParameter(2, updatedAfterThisDate);

        @SuppressWarnings("unchecked")
        List<Allergy> results = query.getResultList();

        return (results);
    }

    // for integrator
    @Override
    public List<Integer> findDemographicIdsUpdatedAfterDate(Date updatedAfterThisDate) {
        String sqlCommand = "select x.demographicNo from Allergy x where x.lastUpdateDate>?1";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, updatedAfterThisDate);

        @SuppressWarnings("unchecked")
        List<Integer> results = query.getResultList();

        return (results);
    }

    /**
     * @return results ordered by lastUpdateDate
     */
    @Override
    public List<Allergy> findByUpdateDateAndId(Date after, int afterId, int limit) {
        var query = entityManager.createQuery("""
                select x from Allergy x
                where x.lastUpdateDate > :after
                  or (x.lastUpdateDate = :after and x.id > :afterId)
                order by x.lastUpdateDate, x.id
                """, Allergy.class);
        query.setParameter("after", after);
        query.setParameter("afterId", afterId);
        setLimit(query, limit);
        return query.getResultList();
    }

    @Override
    public List<Allergy> findByUpdateDate(Date updatedAfterThisDateInclusive, int itemsToReturn) {
        String sqlCommand = "select x from " + modelClass.getSimpleName()
                + " x where x.lastUpdateDate>=?1 order by x.lastUpdateDate";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, updatedAfterThisDateInclusive);
        setLimit(query, itemsToReturn);

        @SuppressWarnings("unchecked")
        List<Allergy> results = query.getResultList();
        return (results);
    }

    /**
     * @return results ordered by lastUpdateDate asc
     */
    @Override
    public List<Allergy> findByProviderDemographicLastUpdateDate(String providerNo, Integer demographicId,
                                                                 Date updatedAfterThisDateExclusive, int itemsToReturn) {
        // the providerNo field is always blank right now... we have no idea which
        // providers did the allery entry
        // String sqlCommand = "select x from "+modelClass.getSimpleName()+" x where
        // x.demographicNo=?1 and x.providerNo=?2 and x.lastUpdateDate>?3 order by
        // x.lastUpdateDate";

        String sqlCommand = "select x from " + modelClass.getSimpleName()
                + " x where x.demographicNo=?1 and x.lastUpdateDate>?2 order by x.lastUpdateDate";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        query.setParameter(2, updatedAfterThisDateExclusive);
        setLimit(query, itemsToReturn);

        @SuppressWarnings("unchecked")
        List<Allergy> results = query.getResultList();
        return (results);
    }

    @Override
    public List<Allergy> findAllCustomAllergiesWithNullNonDrugFlag(int start, int limit) {
        String sqlCommand = "select x from " + modelClass.getSimpleName()
                + " x where x.typeCode=0 and x.nonDrug is NULL order by x.demographicNo";

        Query query = entityManager.createQuery(sqlCommand);
        query.setFirstResult(start);
        query.setMaxResults(limit);

        @SuppressWarnings("unchecked")
        List<Allergy> results = query.getResultList();
        return (results);
    }

    /**
     * Returns lightweight allergy list DTOs for a demographic, ordered by entry date descending.
     *
     * @param demographicNo Integer the demographic identifier
     * @return List&lt;AllergyListItemDTO&gt; ordered by entry date descending; empty if none found
     * @since 2026-04-11
     */
    @Override
    public List<AllergyListItemDTO> findAllergyDTOsByDemographicNo(Integer demographicNo) {
        Query query = entityManager.createQuery("""
                SELECT NEW io.github.carlos_emr.carlos.allergy.dto.AllergyListItemDTO(
                    a.id, a.demographicNo, a.entryDate, a.description, a.reaction,
                    a.archived, a.nonDrug, a.typeCode, a.startDate, a.severityOfReaction,
                    a.onsetOfReaction, a.lifeStage, a.reactionType, a.providerNo)
                FROM Allergy a
                WHERE a.demographicNo = :demoNo
                ORDER BY a.entryDate DESC
                """);
        query.setParameter("demoNo", demographicNo);
        return query.getResultList();
    }

    /**
     * {@inheritDoc}
     *
     * <p>A bulk update bypasses the entity's {@code @PreUpdate} hook, so {@code lastUpdateDate}
     * is set here: integrator and REST sync read changes by that column.</p>
     */
    @Override
    public int archiveIfActive(Integer allergyId, Integer demographicNo) {
        return changeArchived(allergyId, demographicNo, true);
    }

    @Override
    public int activateIfArchived(Integer allergyId, Integer demographicNo) {
        return changeArchived(allergyId, demographicNo, false);
    }

    private int changeArchived(Integer allergyId, Integer demographicNo, boolean archived) {
        Query query = entityManager.createQuery("update Allergy x set x.archived = ?1, x.lastUpdateDate = ?2"
                + " where x.id = ?3 and x.demographicNo = ?4 and x.archived = ?5");
        query.setParameter(1, archived);
        query.setParameter(2, new Date());
        query.setParameter(3, allergyId);
        query.setParameter(4, demographicNo);
        query.setParameter(5, !archived);
        return query.executeUpdate();
    }
}
