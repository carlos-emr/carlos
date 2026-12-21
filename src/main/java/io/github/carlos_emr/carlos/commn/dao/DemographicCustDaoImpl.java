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

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import org.springframework.stereotype.Repository;

@Repository
public class DemographicCustDaoImpl extends AbstractDaoImpl<DemographicCust> implements DemographicCustDao {
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return CdsExportNativeMetadataReadSupport.read(entityManager, CdsExportNativeMetadataReadSupport.Table.DEMOGRAPHIC_CUST);
    }


    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportDemographicRowsAfter(int patient, Long afterId, int limit) {
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.DEMOGRAPHIC_CUST_DEMOGRAPHICS, patient, afterId, limit);
    }


    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.DEMOGRAPHIC_CUST);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.DEMOGRAPHIC_CUST, patient);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.DEMOGRAPHIC_CUST, patient, afterId, limit);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        return CdsExportPatientTableReadSupport.chunk(entityManager, CdsExportPatientTableReadSupport.Plan.DEMOGRAPHIC_CUST, patient, rowId, column, offset, length);
    }

    public DemographicCustDaoImpl() {
        super(DemographicCust.class);
    }

    @Override
    public List<DemographicCust> findMultipleMidwife(Collection<Integer> demographicNos, String oldMidwife) {
        String sql = "select x from DemographicCust x where x.id IN (?1) and x.midwife=?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNos);
        query.setParameter(2, oldMidwife);

        @SuppressWarnings("unchecked")
        List<DemographicCust> results = query.getResultList();
        return results;
    }

    @Override
    public List<DemographicCust> findMultipleResident(Collection<Integer> demographicNos, String oldResident) {
        String sql = "select x from DemographicCust x where x.id IN (?1) and x.resident=?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNos);
        query.setParameter(2, oldResident);

        @SuppressWarnings("unchecked")
        List<DemographicCust> results = query.getResultList();
        return results;
    }

    @Override
    public List<DemographicCust> findMultipleNurse(Collection<Integer> demographicNos, String oldNurse) {
        String sql = "select x from DemographicCust x where x.id IN (?1) and x.nurse=?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographicNos);
        query.setParameter(2, oldNurse);

        @SuppressWarnings("unchecked")
        List<DemographicCust> results = query.getResultList();
        return results;
    }

    @Override
    public List<DemographicCust> findByResident(String resident) {
        String sql = "select x from DemographicCust x where x.resident like ?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, resident);

        @SuppressWarnings("unchecked")
        List<DemographicCust> results = query.getResultList();
        return results;
    }

    @Override
    public Integer select_demoname(String resident, String lastNameRegExp) {
        String sql = "select d.demographic_no from demographic d, demographiccust c where c.cust2=?1 and d.demographic_no=c.demographic_no and d.last_name REGEXP ?2";
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter(1, resident);
        query.setParameter(2, lastNameRegExp);

        @SuppressWarnings("unchecked")
        List<Integer> results = query.getResultList();
        if (results.size() > 0) {
            return results.get(0);
        }
        return null;
    }

    @Override
    public Integer select_demoname1(String nurse, String lastNameRegExp) {
        String sql = "select d.demographic_no from demographic d, demographiccust c where c.cust2=?1 and d.demographic_no=c.demographic_no and d.last_name REGEXP ?2";
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter(1, nurse);
        query.setParameter(2, lastNameRegExp);

        @SuppressWarnings("unchecked")
        List<Integer> results = query.getResultList();
        if (results.size() > 0) {
            return results.get(0);
        }
        return null;
    }

    @Override
    public Integer select_demoname2(String midwife, String lastNameRegExp) {
        String sql = "select d.demographic_no from demographic d, demographiccust c where c.cust2=?1 and d.demographic_no=c.demographic_no and d.last_name REGEXP ?2";
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter(1, midwife);
        query.setParameter(2, lastNameRegExp);

        @SuppressWarnings("unchecked")
        List<Integer> results = query.getResultList();
        if (results.size() > 0) {
            return results.get(0);
        }
        return null;
    }

    @Override
    public List<DemographicCust> findAllByDemographicNumber(int demographic_no) {
        String sql = "select x from DemographicCust x where x.id = ?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demographic_no);

        @SuppressWarnings("unchecked")
        List<DemographicCust> results = query.getResultList();
        return results;
    }

    /** Patient numbers bound per IN list, so one statement's parameter count stays bounded. */
    static final int DEMOGRAPHIC_BATCH_SIZE = 500;

    @Override
    public Map<Integer, DemographicCust> findByDemographicNos(Collection<Integer> demographicNos) {
        Map<Integer, DemographicCust> found = new HashMap<>();
        if (demographicNos == null || demographicNos.isEmpty()) {
            return found;
        }
        List<Integer> ids = new ArrayList<>(demographicNos.stream()
                .filter(Objects::nonNull).filter(id -> id > 0).distinct().sorted().toList());
        for (int offset = 0; offset < ids.size(); offset += DEMOGRAPHIC_BATCH_SIZE) {
            Query query = entityManager.createQuery("select x from DemographicCust x where x.id in (:ids)");
            query.setParameter("ids", ids.subList(offset, Math.min(ids.size(), offset + DEMOGRAPHIC_BATCH_SIZE)));
            @SuppressWarnings("unchecked")
            List<DemographicCust> rows = query.getResultList();
            for (DemographicCust row : rows) {
                found.put(row.getId(), row);
            }
        }
        return found;
    }

}
