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

import java.util.List;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import org.springframework.stereotype.Repository;

@Repository
public class DemographicMergedDaoImpl extends AbstractDaoImpl<DemographicMerged> implements DemographicMergedDao {

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return CdsExportNativeMetadataReadSupport.read(entityManager, CdsExportNativeMetadataReadSupport.Table.DEMOGRAPHIC_MERGES);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.DEMOGRAPHIC_MERGES);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.DEMOGRAPHIC_MERGES, patient);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.DEMOGRAPHIC_MERGES, patient, afterId, limit);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        return CdsExportPatientTableReadSupport.chunk(entityManager, CdsExportPatientTableReadSupport.Plan.DEMOGRAPHIC_MERGES, patient, rowId, column, offset, length);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public List<io.github.carlos_emr.carlos.commn.dto.CdsExportMergeLinkRowDto> findCdsExportActiveMergeLinks(
            List<Integer> charts) {
        if (charts == null || charts.isEmpty() || charts.size() > 500
                || charts.stream().anyMatch(value -> value == null || value < 1)
                || new java.util.HashSet<>(charts).size() != charts.size()) {
            throw new IllegalArgumentException("CDS_EXPORT_MERGE_QUERY_INVALID");
        }
        // Waits for its answer as the selection's other reads do, in the same snapshot.
        @SuppressWarnings("unchecked")
        List<io.github.carlos_emr.carlos.commn.dto.CdsExportMergeLinkRowDto> rows =
                CdsExportStatementWaitReadSupport.waiting(entityManager, entityManager.createQuery(
                        "select new io.github.carlos_emr.carlos.commn.dto.CdsExportMergeLinkRowDto"
                                + "(m.id, m.demographicNo, m.mergedTo) from DemographicMerged m"
                                + " where m.deleted = 0 and (m.demographicNo in :charts"
                                + " or m.mergedTo in :charts) order by m.id",
                        io.github.carlos_emr.carlos.commn.dto.CdsExportMergeLinkRowDto.class))
                        .setParameter("charts", List.copyOf(charts)).getResultList();
        return rows;
    }

    public DemographicMergedDaoImpl() {
        super(DemographicMerged.class);
    }

    @Override
    public List<DemographicMerged> findCurrentByMergedTo(int demographicNo) {
        Query q = entityManager.createQuery("select d from DemographicMerged d where d.mergedTo=?1 and d.deleted=0");
        q.setParameter(1, demographicNo);

        @SuppressWarnings("unchecked")
        List<DemographicMerged> results = q.getResultList();

        return results;
    }

    @Override
    public List<DemographicMerged> findCurrentByDemographicNo(int demographicNo) {
        Query q = entityManager.createQuery("select d from DemographicMerged d where d.demographicNo=?1 and d.deleted=0");
        q.setParameter(1, demographicNo);

        @SuppressWarnings("unchecked")
        List<DemographicMerged> results = q.getResultList();

        return results;
    }

    @Override
    public List<DemographicMerged> findCurrentByDemographicNos(java.util.Collection<Integer> demographicNos) {
        if (demographicNos == null || demographicNos.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        return entityManager.createQuery(
                        "select d from DemographicMerged d where d.demographicNo in :demographicNos and d.deleted = 0",
                        DemographicMerged.class)
                .setParameter("demographicNos", demographicNos)
                .getResultList();
    }

    @Override
    public List<DemographicMerged> findByDemographicNo(int demographicNo) {
        Query q = entityManager.createQuery("select d from DemographicMerged d where d.demographicNo=?1");
        q.setParameter(1, demographicNo);

        @SuppressWarnings("unchecked")
        List<DemographicMerged> results = q.getResultList();

        return results;
    }

    @Override
    public List<DemographicMerged> findActiveByParentAndChildIds(Integer parentId, Integer childId) {
        return entityManager.createQuery("SELECT d FROM DemographicMerged d WHERE d.demographicNo = :child "
                        + "AND d.mergedTo = :parent AND d.deleted = 0 ORDER BY d.id", DemographicMerged.class)
                .setParameter("child", childId).setParameter("parent", parentId).getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<DemographicMerged> findByParentAndChildIds(Integer parentId, Integer childId) {
        Query q = createQuery("d", "d.demographicNo = ?1 AND d.mergedTo = ?2");
        q.setParameter(1, childId);
        q.setParameter(2, parentId);
        return q.getResultList();
    }
    @Override
    public java.util.Set<Integer> findCurrentMergedIds(java.util.Set<Integer> patients) {
        if (patients == null || patients.isEmpty()) return java.util.Set.of();
        List<Integer> ids = new java.util.ArrayList<>(patients.size());
        for (Integer id : patients) {
            if (id != null) ids.add(id);
        }
        if (ids.isEmpty()) return java.util.Set.of();
        java.util.Set<Integer> merged = new java.util.HashSet<>();
        for (int start = 0; start < ids.size(); start += 500) {
            List<Integer> chunk = ids.subList(start, Math.min(start + 500, ids.size()));
            merged.addAll(entityManager.createQuery(
                    "select distinct m.demographicNo from DemographicMerged m"
                            + " where m.deleted=0 and m.demographicNo in :patients", Integer.class)
                    .setParameter("patients", chunk).getResultList());
        }
        return merged;
    }

}
