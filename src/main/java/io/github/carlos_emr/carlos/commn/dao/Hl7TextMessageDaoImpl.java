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

import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import org.springframework.stereotype.Repository;

@Repository
public class Hl7TextMessageDaoImpl extends AbstractDaoImpl<Hl7TextMessage> implements Hl7TextMessageDao {
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return CdsExportNativeMetadataReadSupport.read(entityManager, CdsExportNativeMetadataReadSupport.Table.LABORATORY_MESSAGES);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.LABORATORY_MESSAGES);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        CdsExportPatientTableReadSupport.requireLocalLaboratoryAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.LABORATORY_MESSAGES, patient);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        CdsExportPatientTableReadSupport.requireLocalLaboratoryAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.LABORATORY_MESSAGES, patient, afterId, limit);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        CdsExportPatientTableReadSupport.requireLocalLaboratoryAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.chunk(entityManager, CdsExportPatientTableReadSupport.Plan.LABORATORY_MESSAGES, patient, rowId, column, offset, length);
    }


    public Hl7TextMessageDaoImpl() {
        super(Hl7TextMessage.class);
    }

    @Override
    public List<Hl7TextMessage> findByFileUploadCheckId(int id) {
        Query query = entityManager.createQuery("select x from Hl7TextMessage x where x.fileUploadCheckId = ?1");
        query.setParameter(1, id);

        @SuppressWarnings("unchecked")
        List<Hl7TextMessage> results = query.getResultList();

        return results;
    }

    @Override
    public List<Hl7TextMessage> findByIds(List<Integer> ids) {
        Query query = entityManager.createQuery("SELECT x FROM Hl7TextMessage x WHERE x.id IN :ids");
        query.setParameter("ids", ids);

        @SuppressWarnings("unchecked")
        List<Hl7TextMessage> results = query.getResultList();

        return results;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Integer> getLabResultsSince(Integer demographicNo, Date updateDate) {
        String query = "select m.id from Hl7TextMessage m, PatientLabRouting p WHERE m.id = p.labNo and p.labType='HL7' and p.demographicNo = ?1 and (m.created > ?2 or p.dateModified > ?3) ";
        Query q = entityManager.createQuery(query);

        q.setParameter(1, demographicNo);
        q.setParameter(2, updateDate);
        q.setParameter(3, updateDate);

        List<Integer> result = q.getResultList();

        return result;
    }

    @Override
    public List<Hl7TextMessage> findByDemographicNo(Integer demographicNo, int offset, int limit) {
        String query = "select m from Hl7TextMessage m, PatientLabRouting p WHERE m.id = p.labNo and p.demographicNo = ?1 order by m.created";
        Query q = entityManager.createQuery(query);

        q.setParameter(1, demographicNo);
        q.setFirstResult(offset);
        q.setMaxResults(limit);

        @SuppressWarnings("unchecked")
        List<Hl7TextMessage> results = q.getResultList();

        return results;
    }

    @Override
    public VersionSource findVersionSourceById(Integer id) {
        if (id == null) return null;
        // Avoid fetching Base64 bodies for ordinary sources. A conditional join keeps
        // the type and the required CML or OLIS source in a single database read.
        var rows = entityManager.createQuery("""
                select m.type, payload from Hl7TextMessage m
                left join Hl7TextMessage payload on payload.id = m.id and m.type in ('CML', 'OLIS_HL7')
                where m.id = :id
                """, VersionSource.class).setParameter("id", id).getResultList();
        return rows.isEmpty() ? null : rows.getFirst();
    }

    @Override
    public Map<Integer, Integer> findEncodedLengths(Collection<Integer> ids) {
        if (ids.isEmpty()) return Map.of();
        var lengths = new HashMap<Integer, Integer>();
        for (Object[] row : entityManager.createQuery("""
                select m.id, coalesce(length(m.base64EncodedeMessage), 0)
                  from Hl7TextMessage m where m.id in :ids
                """, Object[].class).setParameter("ids", ids).getResultList()) {
            lengths.put((Integer) row[0], (Integer) row[1]);
        }
        return lengths;
    }

    @Override
    public Map<Integer, String> findTypesByIds(Collection<Integer> ids) {
        if (ids == null || ids.isEmpty()) return Map.of();
        var types = new HashMap<Integer, String>();
        for (Object[] row : entityManager.createQuery(
                "select m.id, m.type from Hl7TextMessage m where m.id in :ids", Object[].class)
                .setParameter("ids", ids).getResultList()) {
            types.put((Integer) row[0], (String) row[1]);
        }
        return types;
    }
}
