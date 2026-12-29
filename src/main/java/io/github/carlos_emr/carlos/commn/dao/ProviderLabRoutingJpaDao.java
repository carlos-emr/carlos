/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clean-room JPA repository implementation of {@link ProviderLabRoutingDao}.
 *
 * @since 2026-12-19
 */
@Repository("providerLabRoutingDao")
@Transactional
public class ProviderLabRoutingJpaDao
        extends AbstractDaoImpl<ProviderLabRoutingModel>
        implements ProviderLabRoutingDao {

    /**
     * Constructs the repository bound to {@link ProviderLabRoutingModel}.
     */
    public ProviderLabRoutingJpaDao() {
        super(ProviderLabRoutingModel.class);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    @NativeSql({"providerLabRoutingLock"})
    public void lockRoutingReport(int labNo) {
        Query query = entityManager.createNativeQuery(
                "INSERT INTO providerLabRoutingLock (lab_no) VALUES (:labNo) "
                        + "ON DUPLICATE KEY UPDATE lab_no = VALUES(lab_no)");
        query.setParameter("labNo", labNo);
        query.executeUpdate();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<ProviderLabRoutingModel> findRoutingForUpdate(
            int labNo, String labType, String providerNo) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT r FROM ProviderLabRoutingModel r "
                        + "WHERE r.labNo = :labNo AND r.labType = :labType AND r.providerNo = :providerNo",
                ProviderLabRoutingModel.class);
        query.setParameter("labNo", labNo);
        query.setParameter("labType", labType);
        query.setParameter("providerNo", providerNo);
        query.setLockMode(LockModeType.PESSIMISTIC_WRITE);

        List<ProviderLabRoutingModel> rows = query.getResultList();
        for (ProviderLabRoutingModel row : rows) {
            entityManager.refresh(row, LockModeType.PESSIMISTIC_WRITE);
        }
        return rows;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int transitionNewRoutingRows(int labNo, String labType, String providerNo, char status) {
        if (status == 'N') {
            return 0;
        }
        Query query = entityManager.createQuery(
                "UPDATE ProviderLabRoutingModel r SET r.status = :targetStatus "
                        + "WHERE r.labNo = :labNo AND r.labType = :labType "
                        + "AND r.providerNo = :providerNo AND r.status = :newStatus");
        query.setParameter("targetStatus", String.valueOf(status));
        query.setParameter("labNo", labNo);
        query.setParameter("labType", labType);
        query.setParameter("providerNo", providerNo);
        query.setParameter("newStatus", STATUS.N.name());
        return query.executeUpdate();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ProviderLabRoutingModel> findAllLabRoutingByIdandType(Integer labNo, String labType) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT r FROM ProviderLabRoutingModel r WHERE r.labNo = :labNo AND r.labType = :labType",
                ProviderLabRoutingModel.class);
        query.setParameter("labNo", labNo);
        query.setParameter("labType", labType);
        return query.getResultList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ProviderLabRoutingModel findByLabNo(int labNo) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT r FROM ProviderLabRoutingModel r WHERE r.labNo = :labNo",
                ProviderLabRoutingModel.class);
        query.setParameter("labNo", labNo);
        return getSingleResultOrNull(query);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ProviderLabRoutingModel findByLabNoAndLabType(int labNo, String labType) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT r FROM ProviderLabRoutingModel r WHERE r.labNo = :labNo AND r.labType = :labType",
                ProviderLabRoutingModel.class);
        query.setParameter("labNo", labNo);
        query.setParameter("labType", labType);
        return getSingleResultOrNull(query);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ProviderLabRoutingModel> findByLabNoAndLabTypeAndProviderNo(
            int labNo, String labType, String providerNo) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT r FROM ProviderLabRoutingModel r "
                        + "WHERE r.labNo = :labNo AND r.labType = :labType AND r.providerNo = :providerNo",
                ProviderLabRoutingModel.class);
        query.setParameter("labNo", labNo);
        query.setParameter("labType", labType);
        query.setParameter("providerNo", providerNo);
        return query.getResultList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ProviderLabRoutingModel> findByLabNoIncludingPotentialDuplicates(int labNo) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT r FROM ProviderLabRoutingModel r WHERE r.labNo = :labNo",
                ProviderLabRoutingModel.class);
        query.setParameter("labNo", labNo);
        return query.getResultList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ProviderLabRoutingModel> findByProviderNo(String providerNo, String status) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT r FROM ProviderLabRoutingModel r WHERE r.providerNo = :providerNo AND r.status = :status",
                ProviderLabRoutingModel.class);
        query.setParameter("providerNo", providerNo);
        query.setParameter("status", status);
        return query.getResultList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public long countByProviderNoAndStatus(String providerNo, String status) {
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(r) FROM ProviderLabRoutingModel r WHERE r.providerNo = :providerNo AND r.status = :status",
                Long.class);
        query.setParameter("providerNo", providerNo);
        query.setParameter("status", status);
        Long count = query.getSingleResult();
        return count == null ? 0L : count;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean existsByProviderNoAndStatus(String providerNo, String status) {
        TypedQuery<Integer> query = entityManager.createQuery(
                "SELECT 1 FROM ProviderLabRoutingModel r WHERE r.providerNo = :providerNo AND r.status = :status",
                Integer.class);
        query.setParameter("providerNo", providerNo);
        query.setParameter("status", status);
        query.setMaxResults(1);
        return !query.getResultList().isEmpty();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ProviderLabRoutingModel> findByStatusANDLabNoType(
            Integer labNo, String labType, String status) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT r FROM ProviderLabRoutingModel r "
                        + "WHERE r.labNo = :labNo AND r.labType = :labType AND r.status = :status",
                ProviderLabRoutingModel.class);
        query.setParameter("labNo", labNo);
        query.setParameter("labType", labType);
        query.setParameter("status", status);
        return query.getResultList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Integer> findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(String docCreator) {
        TypedQuery<Integer> query = entityManager.createQuery(
                "SELECT MAX(r.id) FROM ProviderLabRoutingModel r, Document d "
                        + "WHERE d.documentNo = r.labNo AND r.labType = 'DOC' AND d.doccreator = :docCreator "
                        + "AND r.providerNo IS NOT NULL AND r.providerNo <> '0' AND r.providerNo <> '-1' "
                        + "GROUP BY r.providerNo",
                Integer.class);
        query.setParameter("docCreator", docCreator);
        return query.getResultList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @SuppressWarnings("unchecked")
    public List<Object[]> findProviderAndLabRoutingById(Integer id) {
        Query query = entityManager.createQuery(
                "SELECT p, r FROM Provider p, ProviderLabRoutingModel r "
                        + "WHERE p.providerNo = r.providerNo AND r.id = :id");
        query.setParameter("id", id);
        return query.getResultList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @SuppressWarnings("unchecked")
    public List<Object[]> findProviderAndLabRoutingByIdAndLabType(Integer id, String labType) {
        Query query = entityManager.createQuery(
                "SELECT p, r FROM Provider p, ProviderLabRoutingModel r "
                        + "WHERE p.providerNo = r.providerNo AND r.labNo = :labNo AND r.labType = :labType");
        query.setParameter("labNo", id);
        query.setParameter("labType", labType);
        return query.getResultList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @SuppressWarnings("unchecked")
    public List<Object[]> getProviderLabRoutings(Integer labNo, String labType) {
        Query query = entityManager.createQuery(
                "SELECT p, r FROM Provider p, ProviderLabRoutingModel r "
                        + "WHERE p.providerNo = r.providerNo AND r.labNo = :labNo AND r.labType = :labType");
        query.setParameter("labNo", labNo);
        query.setParameter("labType", labType);
        return query.getResultList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ProviderLabRoutingModel> getProviderLabRoutingDocuments(Integer labNo) {
        if (labNo == null) {
            return List.of();
        }
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT r FROM ProviderLabRoutingModel r "
                        + "WHERE r.labNo = :labNo AND r.labType = :labType "
                        + "ORDER BY r.id ASC",
                ProviderLabRoutingModel.class);
        query.setParameter("labNo", labNo);
        query.setParameter("labType", LAB_TYPE.DOC.name());
        return query.getResultList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @SuppressWarnings("unchecked")
    @NativeSql({"providerLabRouting", "mdsMSH", "mdsPID", "mdsPV1", "mdsZFR", "mdsOBR", "mdsZRG"})
    public List<Object[]> findMdsResultResultDataByManyThings(
            String status,
            String providerNo,
            String patientLastName,
            String patientFirstName,
            String patientHealthNumber) {
        StringBuilder sql = new StringBuilder(
                "SELECT plr.lab_no, MAX(msh.messageConID), plr.status, MAX(pid.patientName), "
                        + "MAX(pid.healthNumber), MAX(pid.sex), MAX(zfr.abnormalFlag), MAX(msh.dateTime), "
                        + "MAX(obr.quantityTiming), MAX(pv1.refDoctor), MIN(zfr.reportFormStatus), "
                        + "MAX(zrg.reportGroupDesc) "
                        + "FROM providerLabRouting plr "
                        + "LEFT JOIN mdsMSH msh ON msh.segmentID = plr.lab_no "
                        + "LEFT JOIN mdsPID pid ON pid.segmentID = plr.lab_no "
                        + "LEFT JOIN mdsPV1 pv1 ON pv1.segmentID = plr.lab_no "
                        + "LEFT JOIN mdsZFR zfr ON zfr.segmentID = plr.lab_no "
                        + "LEFT JOIN mdsOBR obr ON obr.segmentID = plr.lab_no "
                        + "LEFT JOIN mdsZRG zrg ON zrg.segmentID = plr.lab_no "
                        + "WHERE plr.lab_type = 'MDS'");

        Map<String, Object> params = new LinkedHashMap<>();
        if (status != null && !status.isEmpty() && !"%".equals(status)) {
            if (isExactSingleCharStatus(status)) {
                sql.append(" AND plr.status = :status");
                params.put("status", status);
            } else {
                sql.append(" AND COALESCE(plr.status, '') LIKE :status");
                params.put("status", "%" + status + "%");
            }
        }
        if (providerNo == null || providerNo.isBlank() || "%".equals(providerNo)) {
            sql.append(" AND plr.provider_no IS NOT NULL");
        } else if (isLiteralProviderNo(providerNo)) {
            sql.append(" AND plr.provider_no = :providerNo");
            params.put("providerNo", providerNo);
        } else {
            sql.append(" AND plr.provider_no LIKE :providerNo");
            params.put("providerNo", providerNo);
        }

        // Omit blank mdsPID predicates so LEFT JOIN is never collapsed into an INNER JOIN.
        if (patientLastName != null && !patientLastName.isBlank()) {
            sql.append(" AND LOWER(pid.patientName) LIKE :patientLastName");
            params.put("patientLastName", "%" + patientLastName.trim().toLowerCase(Locale.ROOT) + "%");
        }
        if (patientFirstName != null && !patientFirstName.isBlank()) {
            sql.append(" AND LOWER(pid.patientName) LIKE :patientFirstName");
            params.put("patientFirstName", "%" + patientFirstName.trim().toLowerCase(Locale.ROOT) + "%");
        }
        if (patientHealthNumber != null && !patientHealthNumber.isBlank()) {
            sql.append(" AND pid.healthNumber LIKE :healthNumber");
            params.put("healthNumber", "%" + patientHealthNumber.trim() + "%");
        }

        sql.append(" GROUP BY plr.id, plr.lab_no, plr.status ORDER BY plr.lab_no DESC");

        Query query = entityManager.createNativeQuery(sql.toString());
        params.forEach(query::setParameter);
        return query.getResultList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @SuppressWarnings("unchecked")
    @NativeSql({"providerLabRouting", "mdsMSH", "mdsPID", "mdsPV1", "mdsZFR", "mdsOBR", "mdsZRG"})
    public List<Object[]> findMdsResultResultDataByLabNo(Integer labNo) {
        Query query = entityManager.createNativeQuery(
                "SELECT plr.lab_no, MAX(msh.messageConID), MAX(plr.status), MAX(pid.patientName), "
                        + "MAX(pid.healthNumber), MAX(pid.sex), MAX(zfr.abnormalFlag), MAX(msh.dateTime), "
                        + "MAX(obr.quantityTiming), MAX(pv1.refDoctor), MIN(zfr.reportFormStatus), "
                        + "MAX(zrg.reportGroupDesc) "
                        + "FROM providerLabRouting plr "
                        + "LEFT JOIN mdsMSH msh ON msh.segmentID = plr.lab_no "
                        + "LEFT JOIN mdsPID pid ON pid.segmentID = plr.lab_no "
                        + "LEFT JOIN mdsPV1 pv1 ON pv1.segmentID = plr.lab_no "
                        + "LEFT JOIN mdsZFR zfr ON zfr.segmentID = plr.lab_no "
                        + "LEFT JOIN mdsOBR obr ON obr.segmentID = plr.lab_no "
                        + "LEFT JOIN mdsZRG zrg ON zrg.segmentID = plr.lab_no "
                        + "WHERE plr.lab_type = 'MDS' AND plr.lab_no = :labNo GROUP BY plr.lab_no");
        query.setParameter("labNo", labNo);
        return query.getResultList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @SuppressWarnings("unchecked")
    @NativeSql({
        "patientLabRouting", "providerLabRouting", "mdsMSH", "mdsPID", "mdsPV1", "mdsZFR", "mdsOBR", "mdsZRG"
    })
    public List<Object[]> findMdsResultResultDataByDemographicNoAndLabNo(
            Integer demographicNo, Integer labNo) {
        if (demographicNo == null || labNo == null) {
            return Collections.emptyList();
        }
        String sql = "SELECT pat.lab_no, MAX(msh.messageConID), plr.status, MAX(pid.patientName), "
                + "MAX(pid.healthNumber), MAX(pid.sex), MAX(zfr.abnormalFlag), MAX(msh.dateTime), "
                + "MAX(obr.quantityTiming), MAX(pv1.refDoctor), MIN(zfr.reportFormStatus), "
                + "MAX(zrg.reportGroupDesc) "
                + "FROM patientLabRouting pat "
                + "LEFT JOIN providerLabRouting plr ON plr.lab_no = pat.lab_no AND plr.lab_type = 'MDS' "
                + "LEFT JOIN mdsMSH msh ON msh.segmentID = pat.lab_no "
                + "LEFT JOIN mdsPID pid ON pid.segmentID = pat.lab_no "
                + "LEFT JOIN mdsPV1 pv1 ON pv1.segmentID = pat.lab_no "
                + "LEFT JOIN mdsZFR zfr ON zfr.segmentID = pat.lab_no "
                + "LEFT JOIN mdsOBR obr ON obr.segmentID = pat.lab_no "
                + "LEFT JOIN mdsZRG zrg ON zrg.segmentID = pat.lab_no "
                + "WHERE pat.lab_type = 'MDS' AND pat.demographic_no = :demographicNo AND pat.lab_no = :labNo "
                + "GROUP BY pat.lab_no, plr.id, plr.status";
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter("demographicNo", demographicNo);
        query.setParameter("labNo", labNo);
        return query.getResultList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @SuppressWarnings("unchecked")
    @NativeSql({"patientLabRouting", "mdsMSH", "mdsPID", "mdsPV1", "mdsZFR", "mdsOBR", "mdsZRG"})
    public List<Object[]> findMdsResultResultDataByDemoId(String demographicNo) {
        Integer parsedDemoNo = parsePositiveInt(demographicNo);
        if (parsedDemoNo == null) {
            return Collections.emptyList();
        }
        String sql = "SELECT pat.lab_no, MAX(msh.messageConID), MAX(pid.patientName), "
                + "MAX(pid.healthNumber), MAX(pid.sex), MAX(zfr.abnormalFlag), MAX(msh.dateTime), "
                + "MAX(obr.quantityTiming), MAX(pv1.refDoctor), MIN(zfr.reportFormStatus), "
                + "MAX(zrg.reportGroupDesc) "
                + "FROM patientLabRouting pat "
                + "LEFT JOIN mdsMSH msh ON msh.segmentID = pat.lab_no "
                + "LEFT JOIN mdsPID pid ON pid.segmentID = pat.lab_no "
                + "LEFT JOIN mdsPV1 pv1 ON pv1.segmentID = pat.lab_no "
                + "LEFT JOIN mdsZFR zfr ON zfr.segmentID = pat.lab_no "
                + "LEFT JOIN mdsOBR obr ON obr.segmentID = pat.lab_no "
                + "LEFT JOIN mdsZRG zrg ON zrg.segmentID = pat.lab_no "
                + "WHERE pat.lab_type = 'MDS' AND pat.demographic_no = :demographicNo "
                + "GROUP BY pat.lab_no ORDER BY pat.lab_no DESC";
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter("demographicNo", parsedDemoNo);
        return query.getResultList();
    }

    private static boolean isExactSingleCharStatus(String status) {
        if (status.length() != 1) {
            return false;
        }
        char c = status.charAt(0);
        return c != '_' && c != '\\' && c != ' ';
    }

    private static boolean isLiteralProviderNo(String providerNo) {
        return providerNo.indexOf('%') == -1
                && providerNo.indexOf('_') == -1
                && providerNo.indexOf('\\') == -1
                && !providerNo.endsWith(" ");
    }

    private static Integer parsePositiveInt(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (!trimmed.matches("\\d{1,10}")) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(trimmed);
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException _) {
            return null;
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Map<Integer, Integer> countByLabNosAndTypeAndStatus(
            java.util.Collection<Integer> labNos, String labType, String status) {
        if (labNos == null || labNos.isEmpty() || labType == null || status == null) {
            return Collections.emptyMap();
        }
        List<Integer> distinctIds = labNos.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Integer, Integer> counts = new java.util.HashMap<>();
        final int batchSize = 500;
        for (int start = 0; start < distinctIds.size(); start += batchSize) {
            List<Integer> batch = distinctIds.subList(start, Math.min(start + batchSize, distinctIds.size()));
            List<Object[]> rows = entityManager.createQuery(
                            "SELECT r.labNo, COUNT(r.id) FROM ProviderLabRoutingModel r "
                                    + "WHERE r.labNo IN :labNos AND r.labType = :labType AND r.status = :status "
                                    + "GROUP BY r.labNo",
                            Object[].class)
                    .setParameter("labNos", batch)
                    .setParameter("labType", labType)
                    .setParameter("status", status)
                    .getResultList();
            for (Object[] row : rows) {
                Integer labNo = (Integer) row[0];
                Number count = (Number) row[1];
                if (labNo != null && count != null) {
                    counts.put(labNo, count.intValue());
                }
            }
        }
        return counts;
    }
}
