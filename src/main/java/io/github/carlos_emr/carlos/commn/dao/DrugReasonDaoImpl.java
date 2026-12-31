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

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.stereotype.Repository;

@Repository
public class DrugReasonDaoImpl extends AbstractDaoImpl<DrugReason> implements DrugReasonDao {

    private static final int BATCH_SIZE = 500;

    public DrugReasonDaoImpl() {
        super(DrugReason.class);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.DRUG_REASONS);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        CdsExportPatientTableReadSupport.requireLocalDrugReasonAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.DRUG_REASONS, patient);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        CdsExportPatientTableReadSupport.requireLocalDrugReasonAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.DRUG_REASONS, patient, afterId, limit);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        CdsExportPatientTableReadSupport.requireLocalDrugReasonAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.chunk(entityManager, CdsExportPatientTableReadSupport.Plan.DRUG_REASONS, patient, rowId, column, offset, length);
    }

    public boolean addNewDrugReason(DrugReason d) {
        MiscUtils.getLogger().debug("trying to save a drug reason");

        try {
            entityManager.persist(d);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
            return false;
        }
        return true;
    }


    public Boolean hasReason(Integer drugId, String codingSystem, String code, boolean onlyActive) {
        boolean hasReason = false;
        String sqlCommand = "select x from DrugReason x where x.drugId=?1 and x.codingSystem = ?2 and x.code = ?3 and x.archivedFlag = ?4";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, drugId);
        query.setParameter(2, codingSystem);
        query.setParameter(3, code);
        query.setParameter(4, !onlyActive);


        @SuppressWarnings("unchecked")
        List<DrugReason> results = query.getResultList();
        if (results != null && results.size() > 0) {
            hasReason = true;
        }
        return hasReason;
    }


    public List<DrugReason> getReasonsForDrugID(Integer drugId, boolean onlyActive) {

        String sqlCommand = "select x from DrugReason x where x.drugId=?1 and x.archivedFlag = ?2 order by x.id";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, drugId);
        query.setParameter(2, !onlyActive);

        @SuppressWarnings("unchecked")
        List<DrugReason> results = query.getResultList();

        return (results);
    }


    @Override
    public Map<Integer, List<DrugReason>> findActiveReasonsByDrugIds(Collection<Integer> drugIds) {
        if (drugIds == null || drugIds.isEmpty()) {
            return Map.of();
        }
        List<Integer> ids = drugIds.stream().filter(Objects::nonNull).distinct().toList();
        Map<Integer, List<DrugReason>> reasons = new HashMap<>();
        for (int offset = 0; offset < ids.size(); offset += BATCH_SIZE) {
            List<Integer> batch = ids.subList(offset, Math.min(ids.size(), offset + BATCH_SIZE));
            List<DrugReason> rows = entityManager.createQuery("""
                    select r from DrugReason r
                    where r.drugId in (:ids) and r.archivedFlag = false
                    order by r.drugId, r.id
                    """, DrugReason.class)
                    .setParameter("ids", batch)
                    .getResultList();
            for (DrugReason row : rows) {
                reasons.computeIfAbsent(row.getDrugId(), ignored -> new ArrayList<>()).add(row);
            }
        }
        return reasons;
    }

    public List<DrugReason> getReasonsByIcd9CodeAndDemographicNo(String icd9Code, Integer demographicNo) {
        String sqlCommand = "select x from DrugReason x where x.codingSystem=?1 and x.code= ?2 and x.demographicNo = ?3 and x.archivedFlag = ?4";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, "icd9");
        query.setParameter(2, icd9Code);
        query.setParameter(3, demographicNo);
        query.setParameter(4, false);

        @SuppressWarnings("unchecked")
        List<DrugReason> results = query.getResultList();

        return (results);
    }

}
