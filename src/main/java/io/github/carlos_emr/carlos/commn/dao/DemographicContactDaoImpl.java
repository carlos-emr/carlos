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

import java.util.Collections;
import java.util.List;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import org.springframework.stereotype.Repository;

@Repository
public class DemographicContactDaoImpl extends AbstractDaoImpl<DemographicContact> implements DemographicContactDao {

    @Override
    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public DemographicContact findForUpdate(int associationId) {
        return entityManager.find(DemographicContact.class, associationId, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return CdsExportNativeMetadataReadSupport.read(entityManager, CdsExportNativeMetadataReadSupport.Table.DEMOGRAPHIC_CONTACT);
    }


    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.DEMOGRAPHIC_CONTACT);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.DEMOGRAPHIC_CONTACT, patient);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.DEMOGRAPHIC_CONTACT, patient, afterId, limit);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        return CdsExportPatientTableReadSupport.chunk(entityManager, CdsExportPatientTableReadSupport.Plan.DEMOGRAPHIC_CONTACT, patient, rowId, column, offset, length);
    }



    public DemographicContactDaoImpl() {
        super(DemographicContact.class);
    }

    @Override
    public List<DemographicContact> findByDemographicNo(int demographicNo) {
        String sql = "select x from " + this.modelClass.getName() + " x where x.demographicNo=?1 and x.deleted=false";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNo);
        @SuppressWarnings("unchecked")
        List<DemographicContact> dContacts = query.getResultList();
        return dContacts;
    }

    @Override
    public List<DemographicContact> findActiveByDemographicNo(int demographicNo) {
        String sql = "select x from " + this.modelClass.getName()
                + " x where x.demographicNo=?1 and x.deleted=false and x.active=true";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNo);
        @SuppressWarnings("unchecked")
        List<DemographicContact> dContacts = query.getResultList();
        return dContacts;
    }

    @Override
    public List<DemographicContact> findByDemographicNoAndCategory(int demographicNo, String category) {
        String sql = "select x from " + this.modelClass.getName()
                + " x where x.demographicNo=?1 and x.category=?2 and x.deleted=false";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNo);
        query.setParameter(2, category);
        @SuppressWarnings("unchecked")
        List<DemographicContact> dContacts = query.getResultList();
        return dContacts;
    }

    @Override
    public List<DemographicContact> find(int demographicNo, int contactId) {
        String sql = "select x from " + this.modelClass.getName()
                + " x where x.demographicNo=?1 and x.contactId = ?2 and x.deleted=false";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNo);
        query.setParameter(2, Integer.valueOf(contactId).toString());
        @SuppressWarnings("unchecked")
        List<DemographicContact> dContacts = query.getResultList();
        return dContacts;
    }

    /**
     * Finds non-deleted personal demographic links for reciprocal-identity checks.
     * Inactive links remain included to prevent duplicate reciprocal rows.
     *
     * @param demographicNo association owner demographic number
     * @param contactId linked demographic number
     * @return matching personal demographic associations, including inactive links
     */
    @Override
    public List<DemographicContact> findPersonalPatientLinks(int demographicNo, int contactId) {
        var query = entityManager.createQuery("select x from DemographicContact x"
                + " where x.demographicNo=?1 and x.contactId=?2 and x.deleted=false"
                + " and x.category=?3 and x.type=?4", DemographicContact.class);
        query.setParameter(1, demographicNo);
        query.setParameter(2, Integer.toString(contactId));
        query.setParameter(3, DemographicContact.CATEGORY_PERSONAL);
        query.setParameter(4, DemographicContact.TYPE_DEMOGRAPHIC);
        return query.getResultList();
    }

    @Override
    public List<DemographicContact> findAllByContactIdAndCategoryAndType(int contactId, String category, int type) {
        String sql = "select x from " + this.modelClass.getName()
                + " x where x.contactId = ?1 and x.category = ?2 and x.type = ?3";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, Integer.valueOf(contactId).toString());
        query.setParameter(2, category);
        query.setParameter(3, type);

        @SuppressWarnings("unchecked")
        List<DemographicContact> dContacts = query.getResultList();
        return dContacts;
    }

    @Override
    public List<DemographicContact> findAllByDemographicNoAndCategoryAndType(int demographicNo, String category,
                                                                             int type) {
        String sql = "select x from " + this.modelClass.getName()
                + " x where x.demographicNo = ?1 and x.category = ?2 and x.type = ?3 and x.active=true and deleted=false";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNo);
        query.setParameter(2, category);
        query.setParameter(3, type);

        @SuppressWarnings("unchecked")
        List<DemographicContact> dContacts = query.getResultList();
        if (dContacts == null) {
            dContacts = Collections.emptyList();
        }
        return dContacts;
    }

    @Override
    public List<DemographicContact> findSDMByDemographicNo(int demographicNo) {
        String sql = "select x from " + this.modelClass.getName()
                + " x where x.demographicNo = ?1 and x.sdm = 'true'  and x.active=true and deleted=false";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNo);

        @SuppressWarnings("unchecked")
        List<DemographicContact> dContacts = query.getResultList();
        if (dContacts == null) {
            dContacts = Collections.emptyList();
        }
        return dContacts;
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public void updateTeamRole(int id, int patient, String contactId, int type, String role) {
        var rows = entityManager.createQuery("""
                select d from DemographicContact d where d.id = :id and d.demographicNo = :patient
                  and d.contactId = :contactId and d.type = :type and d.category = :category and d.deleted = false
                """, DemographicContact.class)
                .setParameter("id", id)
                .setParameter("patient", patient)
                .setParameter("contactId", contactId)
                .setParameter("type", type)
                .setParameter("category", DemographicContact.CATEGORY_PROFESSIONAL)
                .setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
        if (rows.isEmpty()) {
            throw new org.springframework.dao.OptimisticLockingFailureException("Professional association changed");
        }
        DemographicContact current = rows.getFirst();
        entityManager.refresh(current, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        current.setRole(role);
    }
}
