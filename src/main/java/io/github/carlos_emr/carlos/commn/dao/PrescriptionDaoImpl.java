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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.Date;
import java.util.List;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.Prescription;
import org.springframework.stereotype.Repository;

@Repository
public class PrescriptionDaoImpl extends AbstractDaoImpl<Prescription> implements PrescriptionDao {

    @Override
    @org.springframework.transaction.annotation.Transactional(
            readOnly = true,
            propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<
                    io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column>
            readCdsExportReceiptColumns() {
        return CdsExportNativeMetadataReadSupport.read(
                entityManager, CdsExportNativeMetadataReadSupport.Table.PRESCRIPTIONS);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(
            readOnly = true,
            propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto
            readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(
                entityManager, CdsExportPatientTableReadSupport.Plan.PRESCRIPTIONS);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(
            readOnly = true,
            propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        return CdsExportPatientTableReadSupport.count(
                entityManager, CdsExportPatientTableReadSupport.Plan.PRESCRIPTIONS, patient);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(
            readOnly = true,
            propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto>
            findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        return CdsExportPatientTableReadSupport.page(
                entityManager,
                CdsExportPatientTableReadSupport.Plan.PRESCRIPTIONS,
                patient,
                afterId,
                limit);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(
            readOnly = true,
            propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(
            int patient, long rowId, String column, long offset, int length) {
        return CdsExportPatientTableReadSupport.chunk(
                entityManager,
                CdsExportPatientTableReadSupport.Plan.PRESCRIPTIONS,
                patient,
                rowId,
                column,
                offset,
                length);
    }

    public PrescriptionDaoImpl() {
        super(Prescription.class);
    }

    @Override
    public List<Prescription> findByDemographicId(Integer demographicId) {

        String sqlCommand =
                "select x from " + modelClass.getSimpleName() + " x where x.demographicId=?1";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);

        @SuppressWarnings("unchecked")
        List<Prescription> results = query.getResultList();
        return (results);
    }

    @Override
    public List<Prescription> findByDemographicIdUpdatedAfterDate(
            Integer demographicId, Date afterThisDate) {
        String sqlCommand =
                "select x from "
                        + modelClass.getSimpleName()
                        + " x where x.demographicId=?1 and x.lastUpdateDate>=?2";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        query.setParameter(2, afterThisDate);

        @SuppressWarnings("unchecked")
        List<Prescription> results = query.getResultList();
        return (results);
    }

    @Override
    public List<Prescription> findByDemographicIdUpdatedAfterDateExclusive(
            Integer demographicId, Date afterThisDate) {
        String sqlCommand =
                "select x from "
                        + modelClass.getSimpleName()
                        + " x where x.demographicId=?1 and x.lastUpdateDate>?2";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        query.setParameter(2, afterThisDate);

        @SuppressWarnings("unchecked")
        List<Prescription> results = query.getResultList();
        return (results);
    }

    @Override
    public int updatePrescriptionsByScriptNo(Integer scriptNo, String comment) {
        Query query =
                entityManager.createQuery(
                        "UPDATE Prescription p SET p.comments = ?1, p.rowVersion = p.rowVersion + 1"
                                + " WHERE p.id = ?2");
        query.setParameter(1, comment);
        query.setParameter(2, scriptNo);
        return query.executeUpdate();
    }

    @Override
    public boolean hasExactComments(Integer scriptNo, String comment) {
        @SuppressWarnings("unchecked")
        List<String> stored =
                entityManager
                        .createQuery("SELECT p.comments FROM Prescription p WHERE p.id = ?1")
                        .setParameter(1, scriptNo)
                        .getResultList();
        // Compare literal clinical text in Java, independent of case-insensitive database
        // collation or trailing-space equality. An absent row is never an idempotent success.
        return stored.size() == 1 && java.util.Objects.equals(stored.get(0), comment);
    }

    /**
     * @return results ordered by lastUpdateDate
     */
    @Override
    public List<Prescription> findByUpdateDateAndId(Date after, int afterId, int limit) {
        var query = entityManager.createQuery("""
                select x from Prescription x
                where x.lastUpdateDate > :after
                  or (x.lastUpdateDate = :after and x.id > :afterId)
                order by x.lastUpdateDate, x.id
                """, Prescription.class);
        query.setParameter("after", after);
        query.setParameter("afterId", afterId);
        setLimit(query, limit);
        return query.getResultList();
    }

    @Override
    public List<Prescription> findByUpdateDate(
            Date updatedAfterThisDateExclusive, int itemsToReturn) {
        String sqlCommand =
                "select x from "
                        + modelClass.getSimpleName()
                        + " x where x.lastUpdateDate>?1 order by x.lastUpdateDate";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, updatedAfterThisDateExclusive);
        setLimit(query, itemsToReturn);

        @SuppressWarnings("unchecked")
        List<Prescription> results = query.getResultList();
        return (results);
    }

    /**
     * @return results ordered by lastUpdateDate asc
     */
    @Override
    public List<Prescription> findByProviderDemographicLastUpdateDate(
            String providerNo,
            Integer demographicId,
            Date updatedAfterThisDateExclusive,
            int itemsToReturn) {
        String sqlCommand =
                "select x from "
                        + modelClass.getSimpleName()
                        + " x where x.demographicId=?1 and x.providerNo=?2 and x.lastUpdateDate>?3"
                        + " order by x.lastUpdateDate";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        query.setParameter(2, providerNo);
        query.setParameter(3, updatedAfterThisDateExclusive);
        setLimit(query, itemsToReturn);

        @SuppressWarnings("unchecked")
        List<Prescription> results = query.getResultList();
        return (results);
    }
}
