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

package io.github.carlos_emr.carlos.casemgmt.dao;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.dao.AbstractJpaDao;
import org.springframework.transaction.annotation.Transactional;
import io.github.carlos_emr.carlos.utility.JpqlQueryHelper;

@Transactional
public class CaseManagementNoteExtDAOImpl extends AbstractJpaDao implements CaseManagementNoteExtDAO {

    private static final int BATCH_SIZE = 500;

    // The export caller owns authorization and one bounded read-only source snapshot. No managed note is loaded.
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportNativeMetadataReadSupport.read(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportNativeMetadataReadSupport.Table.CASE_NOTE_EXT);
    }
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.schema(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.CASE_NOTE_EXT);
    }
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.count(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.CASE_NOTE_EXT, patient);
    }
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.page(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.CASE_NOTE_EXT, patient, afterId, limit);
    }
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.chunk(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.CASE_NOTE_EXT, patient, rowId, column, offset, length);
    }


    @Override
    public CaseManagementNoteExt getNoteExt(Long id) {
        CaseManagementNoteExt noteExt = entityManager().find(CaseManagementNoteExt.class, id);
        return noteExt;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<CaseManagementNoteExt> getExtByNote(Long noteId) {
        String hql = "from CaseManagementNoteExt cExt where cExt.noteId = ?1 order by cExt.id desc";
        return (List<CaseManagementNoteExt>) JpqlQueryHelper.find(entityManager(), hql, noteId);
    }

    @Override
    public List<CaseManagementNoteExt> getExtByNotes(Collection<Long> noteIds) {
        if (noteIds == null || noteIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> distinctIds = noteIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<CaseManagementNoteExt> results = new ArrayList<>();
        for (int offset = 0; offset < distinctIds.size(); offset += BATCH_SIZE) {
            List<Long> chunk = distinctIds.subList(offset, Math.min(distinctIds.size(), offset + BATCH_SIZE));
            results.addAll(entityManager().createQuery(
                            "from CaseManagementNoteExt cExt where cExt.noteId in (:noteIds) order by cExt.id desc",
                            CaseManagementNoteExt.class)
                    .setParameter("noteIds", chunk)
                    .getResultList());
        }
        // ORDER BY applies to one query at a time. Restore the promised order across batches.
        if (distinctIds.size() > BATCH_SIZE) {
            results.sort(Comparator.comparing(CaseManagementNoteExt::getId).reversed());
        }
        return results;
    }

    @Override
    public List<CaseManagementNoteExt> getExtByNoteForUpdate(Long noteId) {
        return entityManager().createQuery(
                "from CaseManagementNoteExt e where e.noteId = :noteId order by e.id desc",
                CaseManagementNoteExt.class)
                .setParameter("noteId", noteId)
                .setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
    }

    @Override
    public List getExtByKeyVal(String keyVal) {
        if (keyVal == null) return Collections.emptyList();
        String hql = "from CaseManagementNoteExt cExt where cExt.keyVal = ?1";
        return JpqlQueryHelper.find(entityManager(), hql, keyVal);
    }

    @Override
    public List getExtByValue(String keyVal, String value) {
        if (keyVal == null || value == null) return Collections.emptyList();
        String hql = "from CaseManagementNoteExt cExt where cExt.keyVal = ?1 and cExt.value like ?2";
        return JpqlQueryHelper.find(entityManager(), hql, keyVal, value);
    }

    @Override
    public List getExtBeforeDate(String keyVal, Date dateValue) {
        if (keyVal == null || dateValue == null) return Collections.emptyList();
        String hql = "from CaseManagementNoteExt cExt where cExt.keyVal = ?1 and cExt.dateValue <= ?2";
        return JpqlQueryHelper.find(entityManager(), hql, keyVal, dateValue);
    }

    @Override
    public List getExtAfterDate(String keyVal, Date dateValue) {
        if (keyVal == null || dateValue == null) return Collections.emptyList();
        String hql = "from CaseManagementNoteExt cExt where cExt.keyVal = ?1 and cExt.dateValue >= ?2";
        return JpqlQueryHelper.find(entityManager(), hql, keyVal, dateValue);
    }

    @Override
    public void save(CaseManagementNoteExt cExt) {
        entityManager().persist(cExt);
    }

    @Override
    public void update(CaseManagementNoteExt cExt) {
        entityManager().merge(cExt);
    }
}
