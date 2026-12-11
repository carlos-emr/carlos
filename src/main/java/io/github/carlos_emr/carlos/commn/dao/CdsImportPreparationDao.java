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
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeBaselineCodec;
import org.springframework.stereotype.Repository;

import java.io.IOException;
import java.util.Set;
import java.util.function.Consumer;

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

    private record MedicationReceiptKey(String id, String references, String targetDigest) {
        boolean appliesTo(Set<String> targets) {
            try {
                return CdsNativeBaselineCodec.referenceDigests(references, targetDigest)
                        .keySet().stream().anyMatch(targets::contains);
            } catch (IOException | IllegalArgumentException damagedReceipt) {
                // Let the resolver fail closed if the receipt cannot identify its medications.
                return true;
            }
        }
        @Override public String toString() { return "MedicationReceiptKey[protected]"; }
    }

    /** Pages receipt references and reads one matching or damaged receipt's payload at a time. */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public void forEachMedicationReceipt(int demographicNo, Set<String> targets, Consumer<MedicationReceipt> consumer) {
        if (targets.isEmpty()) return;
        var keys = entityManager.createQuery("""
                select u.id, u.targetReferences, u.targetDigest
                from CdsImportPatient patient
                join CdsImportUnit u on u.runId = patient.runId and u.patientKey = patient.patientKey
                where patient.targetDemographicNo = :patient and patient.held = false
                  and patient.state in ('COMPLETE', 'COMPLETE_WITH_NONLOSSY_WARNINGS', 'ALREADY_COMPLETE')
                  and u.category = 'MedicationsAndTreatments' and u.state in ('COMMITTED', 'ALREADY_COMPLETE')
                  and u.id > :afterId
                order by u.id
                """, MedicationReceiptKey.class).setParameter("patient", demographicNo).setMaxResults(64);
        var details = entityManager.createQuery("""
                select u.targetReferences, u.targetDigest, u.nativeBaseline, u.sourceDigest,
                       p.sourceDigest, p.optionsDigest, p.rulesetDigest, p.payloadType, p.payload, p.digest, u.unitKey
                from CdsImportUnit u
                left join CdsImportPreparation p on p.runId = u.runId and p.unitKey = u.unitKey
                where u.id = :id
                """, MedicationReceipt.class);
        String afterId = "";
        while (true) {
            var page = keys.setParameter("afterId", afterId).getResultList();
            for (var key : page) {
                if (key.appliesTo(targets)) {
                    details.setParameter("id", key.id()).getResultList().forEach(consumer);
                }
            }
            if (page.size() < 64) return;
            afterId = page.getLast().id();
        }
    }

    public CdsImportPreparationDao(){super(CdsImportPreparation.class); }
    public CdsImportPreparation get(String id){return entityManager.find(CdsImportPreparation.class, id); }
}
