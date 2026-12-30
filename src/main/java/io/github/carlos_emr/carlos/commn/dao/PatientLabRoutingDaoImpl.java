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

import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;

import io.github.carlos_emr.carlos.commn.model.LabPatientPhysicianInfo;
import io.github.carlos_emr.carlos.commn.model.LabTestResults;
import io.github.carlos_emr.carlos.commn.model.MdsMSH;
import io.github.carlos_emr.carlos.commn.model.MdsOBX;
import io.github.carlos_emr.carlos.commn.model.MdsZRG;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import org.springframework.stereotype.Repository;

@Repository
public class PatientLabRoutingDaoImpl extends AbstractDaoImpl<PatientLabRouting> implements PatientLabRoutingDao {
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return CdsExportNativeMetadataReadSupport.read(entityManager, CdsExportNativeMetadataReadSupport.Table.LABORATORY_ROUTING);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.LABORATORY_ROUTING);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        CdsExportPatientTableReadSupport.requireLocalLaboratoryAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.LABORATORY_ROUTING, patient);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        CdsExportPatientTableReadSupport.requireLocalLaboratoryAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.LABORATORY_ROUTING, patient, afterId, limit);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        CdsExportPatientTableReadSupport.requireLocalLaboratoryAssociations(entityManager, patient);
        return CdsExportPatientTableReadSupport.chunk(entityManager, CdsExportPatientTableReadSupport.Plan.LABORATORY_ROUTING, patient, rowId, column, offset, length);
    }



    public PatientLabRoutingDaoImpl() {
        super(PatientLabRouting.class);
    }

    /**
     * Finds routing record containing reference to the demographic record with the
     * specified lab type and lab results reference number.
     *
     * @param labType Type of the lab record to look up
     * @param labNo   Number of the lab record to look up
     * @return Returns the container pointing to the demographics or null of no
     * matching container is found.
     */
    @Override
    public PatientLabRouting findDemographics(String labType, Integer labNo) {
        String sqlCommand = "select x from " + this.modelClass.getName() + " x where x.labType=?1 and x.labNo=?2";
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, labType);
        query.setParameter(2, labNo);
        return (getSingleResultOrNull(query));
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<PatientLabRouting> findDocByDemographic(Integer docNum) {

        String query = "select x from " + this.modelClass.getName() + " x where x.labNo=?1 and x.labType=?2";
        Query q = entityManager.createQuery(query);

        q.setParameter(1, docNum);
        q.setParameter(2, "DOC");

        return q.getResultList();
    }

    @Override
    public List<PatientLabRouting> findDocRoutesByDocumentNos(Collection<Integer> documentNos) {
        if (documentNos.isEmpty()) return List.of();
        return entityManager.createQuery("""
                select x from PatientLabRouting x
                where x.labNo in :documentNos and x.labType = 'DOC'
                """, PatientLabRouting.class).setParameter("documentNos", documentNos).getResultList();
    }

    @Override
    public List<PatientLabRouting> findRoutesByLabNos(Collection<Integer> labNos) {
        if (labNos.isEmpty()) return List.of();
        return entityManager.createQuery("select x from PatientLabRouting x where x.labNo in :labNos",
                PatientLabRouting.class).setParameter("labNos", labNos).getResultList();
    }

    @Override
    public PatientLabRouting findByLabNo(int labNo) {
        String query = "select x from " + this.modelClass.getName() + " x where x.labNo=?1";
        Query q = entityManager.createQuery(query);
        q.setParameter(1, labNo);
        return this.getSingleResultOrNull(q);
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    public List<PatientLabRouting> findByLabNoAndLabType(int labNo, String labType) {
        return reportRoutings(labNo, labType).getResultList();
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public List<PatientLabRouting> findByLabNoAndLabTypeForUpdate(int labNo, String labType) {
        List<PatientLabRouting> rows = reportRoutings(labNo, labType)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
        for (PatientLabRouting row : rows) {
            entityManager.refresh(row, LockModeType.PESSIMISTIC_WRITE);
        }
        return rows;
    }

    private TypedQuery<PatientLabRouting> reportRoutings(int labNo, String labType) {
        return entityManager.createQuery("select x from PatientLabRouting x where x.labNo=?1 and x.labType=?2",
                        PatientLabRouting.class)
                .setParameter(1, labNo).setParameter(2, labType);
    }

    /**
     * Finds unique test names for a patient
     *
     * @param demoId  Demographic ID for the patient
     * @param labType Lab type to find test for
     * @return Returns a list of triples containing lab type, observation identifier
     * and observation result status
     */
    @SuppressWarnings("unchecked")
    @Override
    public List<Object[]> findUniqueTestNames(Integer demoId, String labType) {
        String sql = "SELECT DISTINCT p.labType, x.observationIdentifier, x.observationResultStatus " +
                "FROM MdsOBX x, MdsMSH m, PatientLabRouting p " +
                "WHERE p.demographicNo = ?1 " +
                "AND m.id = p.labNo " +
                "AND x.id = m.id " +
                "AND p.labType = ?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demoId);
        query.setParameter(2, labType);
        return query.getResultList();
    }

    /**
     * Finds unique test names for a patient
     *
     * @param demoId  Demographic ID for the patient
     * @param labType Lab type to find test for
     * @return Returns a list of triples containing {@link MdsOBX}, {@link MdsMSH},
     * {@link PatientLabRouting}
     */
    @SuppressWarnings("unchecked")
    @Override
    public List<Object[]> findTests(Integer demoId, String labType) {
        String sql = "SELECT x, m, p FROM io.github.carlos_emr.carlos.commn.model.MdsOBX x, io.github.carlos_emr.carlos.commn.model.MdsMSH m, PatientLabRouting p WHERE p.demographicNo = ?1 AND m.id = p.labNo AND x.id = m.id AND p.labType = ?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demoId);
        query.setParameter(2, labType);
        return query.getResultList();
    }

    /**
     * Finds unique test names for a patient
     *
     * @param demoNo  Demographic ID for the patient
     * @param labType Lab type to find test for
     * @return Returns a list of pairs containing lab type and observation
     * identifier
     */
    @SuppressWarnings("unchecked")
    @Override
    public List<Object[]> findUniqueTestNamesForPatientExcelleris(Integer demoNo, String labType) {
        String sql = "SELECT DISTINCT p.labType, x.observationIdentifier FROM PatientLabRouting p, Hl7Msh m, Hl7Pid pi, Hl7Obr r, Hl7Obx x WHERE p.demographicNo = ?1 AND p.labNo = m.messageId AND pi.messageId = m.messageId AND r.pidId = pi.id AND r.id = x.obrId AND p.labType = ?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, demoNo);
        query.setParameter(2, labType);
        return query.getResultList();
    }

    /**
     * Finds lab routings for the specified demographic and lab type
     *
     * @param demoNo  Demographic to find labs for
     * @param labType Type of the lab to get routings for
     * @return Returns the routings found.
     */
    @SuppressWarnings("unchecked")
    @Override
    public List<PatientLabRouting> findByDemographicAndLabType(Integer demoNo, String labType) {
        Query query = createQuery("r", "r.demographicNo = ?1 AND r.labType = ?2");
        query.setParameter(1, demoNo);
        query.setParameter(2, labType);
        return query.getResultList();
    }

    /**
     * Finds all routings and tests for the specified demographic and lab
     *
     * @param demoNo  Demographic to find tests for
     * @param labType Lab type to find tests for
     * @return Returns a list of triples containing {@link PatientLabRouting},
     * {@link LabTestResults}, {@link LabPatientPhysicianInfo}
     */
    @SuppressWarnings("unchecked")
    @Override
    public List<Object[]> findRoutingsAndTests(Integer demoNo, String labType, String testName) {
        String sql = "SELECT p, ltr, lpp FROM PatientLabRouting p, LabTestResults ltr, LabPatientPhysicianInfo lpp WHERE p.labType = ?1 AND p.demographicNo = ?2 AND p.labNo = ltr.labPatientPhysicianInfoId AND ltr.testName = ?3 AND ltr.labPatientPhysicianInfoId = lpp.id ORDER BY lpp.collectionDate";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, labType);
        query.setParameter(2, demoNo);
        query.setParameter(3, testName);
        return query.getResultList();
    }

    /**
     * Finds all routings and tests for the specified demographic and lab
     *
     * @param demoNo  Demographic to find tests for
     * @param labType Lab type to find tests for
     * @return Returns a list of triples containing {@link PatientLabRouting},
     * {@link LabTestResults}, {@link LabPatientPhysicianInfo}
     */
    @SuppressWarnings("unchecked")
    @Override
    public List<Object[]> findRoutingsAndTests(Integer demoNo, String labType) {
        String sql = "SELECT p, ltr, lpp FROM PatientLabRouting p, LabTestResults ltr, LabPatientPhysicianInfo lpp WHERE p.labType = ?1 AND p.demographicNo = ?2 AND p.labNo = ltr.labPatientPhysicianInfoId AND ltr.labPatientPhysicianInfoId = lpp.id AND ltr.testName <> '' ORDER BY lpp.collectionDate";

        Query query = entityManager.createQuery(sql);
        query.setParameter(1, labType);
        query.setParameter(2, demoNo);
        return query.getResultList();
    }

    private static String escapeLike(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Object[]> findMdsRoutings(Integer demoNo, String testName, String labType) {
        // segmentID identifies the report, so Hibernate cannot use it to distinguish OBX entities.
        String sql = "SELECT m, x.observationIdentifier, x.observationResultStatus, x.observationValue, x.abnormalFlags "
                + "FROM MdsOBX x, MdsMSH m WHERE x.id = m.id "
                + "AND EXISTS (SELECT p.id FROM PatientLabRouting p WHERE p.labType = ?1 "
                + "AND p.demographicNo = ?2 AND p.labNo = m.id) "
                + "AND (x.observationIdentifier like ?3 escape '!' OR x.observationIdentifier like ?4 escape '!') "
                + "ORDER BY m.dateTime, m.id, x.associatedOBR, x.obxId";

        String escapedTestName = escapeLike(testName);
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, labType);
        query.setParameter(2, demoNo);
        query.setParameter(3, "%^" + escapedTestName);
        query.setParameter(4, "%^" + escapedTestName + "^%");
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Object[]> findHl7InfoForRoutingsAndTests(Integer demoNo, String labType, String testName) {
        // A result belongs to the order its obr_id names. Joining the two rows' own ids, as OSCAR 19
        // did, dropped the patient's results and showed another patient's result whose obx_id
        // happened to equal this patient's obr_id (#6912).
        String sql = "SELECT p, m, pi, r, x, c FROM PatientLabRouting p, Hl7Msh m, Hl7Pid pi, Hl7Obr r, Hl7Obx x, Hl7Orc c WHERE p.labType = ?1 AND p.demographicNo = ?2 AND x.observationIdentifier like ?3 AND p.labNo = m.messageId AND pi.messageId = m.messageId AND r.pidId = pi.id AND c.pidId = pi.id AND r.id = x.obrId ORDER BY r.oberservationDateTime";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, labType);
        query.setParameter(2, demoNo);
        query.setParameter(3, testName);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Object[]> findResultsByDemographicAndLabType(Integer demographicNo, String labType) {
        String sql = "SELECT p, msh, zrg FROM PatientLabRouting p, " + MdsMSH.class.getName() + " msh, " + MdsZRG.class.getName() + " zrg WHERE p.labNo = msh.id AND p.labNo = zrg.id AND p.labType = ?1 AND p.demographicNo = ?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, labType);
        query.setParameter(2, demographicNo);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Integer> findDemographicIdsSince(Date date) {
        String query = "select x.demographicNo from " + this.modelClass.getName() + " x where x.dateModified > ?1";
        Query q = entityManager.createQuery(query);

        q.setParameter(1, date);

        List<Integer> results = q.getResultList();

        return results;
    }

    @Override
    public List<Integer> findLabNosForDemographic(Integer demographicNo, String labType, Collection<Integer> labNos) {
        if (demographicNo == null || labType == null || labNos == null || labNos.isEmpty()) {
            return Collections.emptyList();
        }
        // Constant JPQL; every value, including the IN list, is a bound parameter.
        Query query = entityManager.createQuery("select distinct x.labNo from PatientLabRouting x"
                + " where x.demographicNo = :demographicNo and x.labType = :labType and x.labNo in (:labNos)");
        query.setParameter("demographicNo", demographicNo);
        query.setParameter("labType", labType);
        query.setParameter("labNos", labNos);

        @SuppressWarnings("unchecked")
        List<Integer> owned = query.getResultList();
        return owned;
    }

    @Override
    public List<String> findLabSourcesForPatient(int labNo, int demographicNo) {
        return entityManager.createQuery("select distinct p.labType from PatientLabRouting p where p.labNo = :labNo and p.demographicNo = :demographicNo and p.labType in ('HL7', 'MDS', 'CML', 'BCP')", String.class)
                .setParameter("labNo", labNo).setParameter("demographicNo", demographicNo).getResultList();
    }

    @Override
    public Map<Integer, Set<Integer>> findDemographicNosByLabTypeAndLabNos(
            String labType, Collection<Integer> labNos) {
        if (labType == null || labNos == null || labNos.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Integer> distinctIds = labNos.stream().filter(Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Integer, Set<Integer>> owners = new HashMap<>();
        // Only two integers per distinct route, no message bodies or report entities.
        final int batchSize = 2_000;
        for (int start = 0; start < distinctIds.size(); start += batchSize) {
            List<Integer> batch = distinctIds.subList(start, Math.min(start + batchSize, distinctIds.size()));
            List<Object[]> rows = entityManager.createQuery(
                            "SELECT DISTINCT x.labNo, x.demographicNo FROM PatientLabRouting x "
                                    + "WHERE x.labType = :labType AND x.labNo IN :labNos",
                            Object[].class)
                    .setParameter("labType", labType)
                    .setParameter("labNos", batch)
                    .getResultList();
            for (Object[] row : rows) {
                owners.computeIfAbsent((Integer) row[0], ignored -> new HashSet<>()).add((Integer) row[1]);
            }
        }
        return owners;
    }

    @Override
    public Map<Integer, Integer> findFirstDemographicNosByLabTypeAndLabNos(
            String labType, Collection<Integer> labNos) {
        Map<Integer, Integer> firstDemoByLabNo = new HashMap<>();
        findDemographicNosByLabTypeAndLabNos(labType, labNos).forEach((labNo, owners) -> {
            // The legacy lookup has no ordering. A different index can put a zero route before
            // an older patient route, so only use the projection when all routes agree.
            if (owners.size() == 1) {
                firstDemoByLabNo.put(labNo, owners.iterator().next());
            } else {
                Optional.ofNullable(findDemographics(labType, labNo))
                        .ifPresent(route -> firstDemoByLabNo.put(labNo, route.getDemographicNo()));
            }
        });
        return firstDemoByLabNo;
    }

}
