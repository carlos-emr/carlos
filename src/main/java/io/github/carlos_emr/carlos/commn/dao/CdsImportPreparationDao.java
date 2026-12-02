/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.CdsImportPreparation;
import org.springframework.stereotype.Repository;

/** Prepared DTO storage; domain orchestration and fencing remain in the service. */
@Repository
public class CdsImportPreparationDao extends AbstractDaoImpl<CdsImportPreparation> implements CdsExportRetainedTableReadDao {

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportRetainedSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.IMPORT_PREPARATIONS);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRetainedRows(int patient, java.util.Set<String> categories) {
        return CdsExportPatientTableReadSupport.retainedCount(entityManager, CdsExportPatientTableReadSupport.Plan.IMPORT_PREPARATIONS, patient, categories);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawKeyRowDto> findCdsExportRetainedRowsAfter(
            int patient, java.util.Set<String> categories, String afterId, int limit) {
        return CdsExportPatientTableReadSupport.retainedPage(entityManager, CdsExportPatientTableReadSupport.Plan.IMPORT_PREPARATIONS, patient, categories, afterId, limit);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportRetainedChunk(int patient, java.util.Set<String> categories, String rowId, String column, long offset, int length) {
        return CdsExportPatientTableReadSupport.retainedChunk(entityManager, CdsExportPatientTableReadSupport.Plan.IMPORT_PREPARATIONS, patient, categories, rowId, column, offset, length);
    }

    /** Only the immutable receipt and preparation fields used to interpret a medication read. */
    public record MedicationReceipt(String references, String targetDigest, String baseline, String unitSource,
                                    String preparedSource, String options, String ruleset, String type,
                                    String payload, String preparationDigest, String checkpointKey) {
        public MedicationReceipt(String references, String targetDigest, String baseline, String unitSource,
                                 String preparedSource, String options, String ruleset, String type,
                                 String payload, String preparationDigest) {
            this(references, targetDigest, baseline, unitSource, preparedSource, options, ruleset, type, payload, preparationDigest, null);
        }
        @Override public String toString() { return "MedicationReceipt[protected]"; }
    }

    /** Reads applied medication receipts in one patient-scoped query. A missing preparation remains visible. */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public void forEachMedicationReceipt(int demographicNo, java.util.function.Consumer<MedicationReceipt> consumer) {
        var query = entityManager.createQuery("""
                select u.targetReferences, u.targetDigest, u.nativeBaseline, u.sourceDigest,
                       p.sourceDigest, p.optionsDigest, p.rulesetDigest, p.payloadType, p.payload, p.digest, u.unitKey
                from CdsImportPatient patient
                join CdsImportUnit u on u.runId = patient.runId and u.patientKey = patient.patientKey
                left join CdsImportPreparation p on p.runId = u.runId and p.unitKey = u.unitKey
                where patient.targetDemographicNo = :patient and patient.held = false
                  and patient.state in ('COMPLETE', 'COMPLETE_WITH_NONLOSSY_WARNINGS', 'ALREADY_COMPLETE')
                  and u.category = 'MedicationsAndTreatments' and u.state in ('COMMITTED', 'ALREADY_COMPLETE')
                """, MedicationReceipt.class).setParameter("patient", demographicNo);
        try (var receipts = query.getResultStream()) {
            receipts.forEachOrdered(consumer);
        }
    }

    public CdsImportPreparationDao(){super(CdsImportPreparation.class); }
    public CdsImportPreparation get(String id){return entityManager.find(CdsImportPreparation.class, id); }
}
