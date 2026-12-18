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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;

import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;

import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clean-room JPA implementation of {@link ProviderLabRoutingDao}.
 *
 * @since 2026-12-18
 */
@Repository
@Transactional
public class JpaProviderLabRoutingDao extends AbstractDaoImpl<ProviderLabRoutingModel>
        implements ProviderLabRoutingDao {

    public JpaProviderLabRoutingDao() {
        super(ProviderLabRoutingModel.class);
    }

    @Override
    @NativeSql({"providerLabRoutingLock"})
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockRoutingReport(int labNo) {
        Query query = entityManager.createNativeQuery(
                "INSERT INTO providerLabRoutingLock (lab_no) VALUES (:labNo) "
                        + "ON DUPLICATE KEY UPDATE lab_no = VALUES(lab_no)");
        query.setParameter("labNo", labNo);
        query.executeUpdate();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<ProviderLabRoutingModel> findRoutingForUpdate(int labNo, String labType, String providerNo) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT r FROM ProviderLabRoutingModel r "
                        + "WHERE r.labNo = :labNo AND r.labType = :labType AND r.providerNo = :providerNo "
                        + "ORDER BY r.id ASC",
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

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int transitionNewRoutingRows(int labNo, String labType, String providerNo, char status) {
        if (status == 'N') {
            return 0;
        }
        return entityManager.createQuery(
                "UPDATE ProviderLabRoutingModel r SET r.status = :targetStatus "
                        + "WHERE r.labNo = :labNo AND r.labType = :labType "
                        + "AND r.providerNo = :providerNo AND r.status = 'N'")
                .setParameter("targetStatus", String.valueOf(status))
                .setParameter("labNo", labNo)
                .setParameter("labType", labType)
                .setParameter("providerNo", providerNo)
                .executeUpdate();
    }

    @Override
    public List<ProviderLabRoutingModel> findAllLabRoutingByIdandType(Integer labNo, String labType) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT r FROM ProviderLabRoutingModel r WHERE r.labNo = :labNo AND r.labType = :labType",
                ProviderLabRoutingModel.class);
        query.setParameter("labNo", labNo);
        query.setParameter("labType", labType);
        return query.getResultList();
    }

    @Override
    public ProviderLabRoutingModel findByLabNo(int labNo) {
        Query query = entityManager.createQuery(
                "SELECT r FROM ProviderLabRoutingModel r WHERE r.labNo = :labNo");
        query.setParameter("labNo", labNo);
        return getSingleResultOrNull(query);
    }

    @Override
    public ProviderLabRoutingModel findByLabNoAndLabType(int labNo, String labType) {
        Query query = entityManager.createQuery(
                "SELECT r FROM ProviderLabRoutingModel r WHERE r.labNo = :labNo AND r.labType = :labType");
        query.setParameter("labNo", labNo);
        query.setParameter("labType", labType);
        return getSingleResultOrNull(query);
    }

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

    @Override
    public List<ProviderLabRoutingModel> findByLabNoIncludingPotentialDuplicates(int labNo) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT r FROM ProviderLabRoutingModel r WHERE r.labNo = :labNo",
                ProviderLabRoutingModel.class);
        query.setParameter("labNo", labNo);
        return query.getResultList();
    }

    @Override
    public List<ProviderLabRoutingModel> findByProviderNo(String providerNo, String status) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT r FROM ProviderLabRoutingModel r WHERE r.providerNo = :providerNo AND r.status = :status",
                ProviderLabRoutingModel.class);
        query.setParameter("providerNo", providerNo);
        query.setParameter("status", status);
        return query.getResultList();
    }

    @Override
    public List<ProviderLabRoutingModel> findByStatusANDLabNoType(Integer labNo, String labType, String status) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT r FROM ProviderLabRoutingModel r "
                        + "WHERE r.labNo = :labNo AND r.labType = :labType AND r.status = :status",
                ProviderLabRoutingModel.class);
        query.setParameter("labNo", labNo);
        query.setParameter("labType", labType);
        query.setParameter("status", status);
        return query.getResultList();
    }

    @Override
    public List<Integer> findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(String docCreator) {
        TypedQuery<Integer> query = entityManager.createQuery(
                "SELECT MAX(r.id) FROM ProviderLabRoutingModel r, Document d "
                        + "WHERE d.documentNo = r.labNo AND d.doccreator = :docCreator "
                        + "AND r.providerNo IS NOT NULL AND r.providerNo <> '0' AND r.providerNo <> '-1' "
                        + "GROUP BY r.providerNo",
                Integer.class);
        query.setParameter("docCreator", docCreator);
        return query.getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Object[]> findProviderAndLabRoutingById(Integer id) {
        Query query = entityManager.createQuery(
                "SELECT p, r FROM Provider p, ProviderLabRoutingModel r "
                        + "WHERE p.providerNo = r.providerNo AND r.id = :id");
        query.setParameter("id", id);
        return query.getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Object[]> findProviderAndLabRoutingByIdAndLabType(Integer id, String labType) {
        Query query = entityManager.createQuery(
                "SELECT p, r FROM Provider p, ProviderLabRoutingModel r "
                        + "WHERE p.providerNo = r.providerNo AND r.labNo = :id AND r.labType = :labType");
        query.setParameter("id", id);
        query.setParameter("labType", labType);
        return query.getResultList();
    }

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

    @Override
    @NativeSql({"providerLabRouting", "mdsMSH", "mdsPID", "mdsPV1", "mdsZFR", "mdsOBR", "mdsZRG"})
    @SuppressWarnings("unchecked")
    public List<Object[]> findMdsResultResultDataByManyThings(
            String status,
            String providerNo,
            String patientLastName,
            String patientFirstName,
            String patientHealthNumber) {
        String statusLike = "%" + StringUtils.defaultString(status) + "%";
        String providerLike = StringUtils.isBlank(providerNo) ? "%" : providerNo;

        StringBuilder sql = new StringBuilder();
        sql.append("SELECT plr.lab_no, MAX(msh.messageConID), plr.status, ")
                .append("MAX(pid.patientName), MAX(pid.healthNumber), MAX(pid.sex), ")
                .append("MAX(zfr.abnormalFlag), MAX(msh.dateTime), MAX(obr.quantityTiming), ")
                .append("MAX(pv1.refDoctor), MIN(zfr.reportFormStatus), MAX(zrg.reportGroupDesc) ")
                .append("FROM providerLabRouting plr ")
                .append("LEFT JOIN mdsMSH msh ON msh.segmentID = plr.lab_no ")
                .append("LEFT JOIN mdsPID pid ON pid.segmentID = plr.lab_no ")
                .append("LEFT JOIN mdsPV1 pv1 ON pv1.segmentID = plr.lab_no ")
                .append("LEFT JOIN mdsZFR zfr ON zfr.segmentID = plr.lab_no ")
                .append("LEFT JOIN mdsOBR obr ON obr.segmentID = plr.lab_no ")
                .append("LEFT JOIN mdsZRG zrg ON zrg.segmentID = plr.lab_no ")
                .append("WHERE plr.lab_type = 'MDS' ")
                .append("AND plr.status LIKE :statusLike ")
                .append("AND plr.provider_no LIKE :providerLike ");

        boolean filterName = StringUtils.isNotBlank(patientLastName) || StringUtils.isNotBlank(patientFirstName);
        boolean filterHin = StringUtils.isNotBlank(patientHealthNumber);
        if (filterName) {
            sql.append("AND pid.patientName LIKE :patientNameLike ");
        }
        if (filterHin) {
            sql.append("AND pid.healthNumber LIKE :healthNumberLike ");
        }
        sql.append("GROUP BY plr.id, plr.lab_no, plr.status ORDER BY plr.lab_no DESC, plr.id DESC");

        Query query = entityManager.createNativeQuery(sql.toString());
        query.setParameter("statusLike", statusLike);
        query.setParameter("providerLike", providerLike);
        if (filterName) {
            String namePattern = StringUtils.defaultString(patientLastName) + "^"
                    + StringUtils.defaultString(patientFirstName) + "%";
            query.setParameter("patientNameLike", namePattern);
        }
        if (filterHin) {
            query.setParameter("healthNumberLike", "%" + patientHealthNumber.trim() + "%");
        }
        return query.getResultList();
    }

    @Override
    @NativeSql({"patientLabRouting", "providerLabRouting", "mdsMSH", "mdsPID", "mdsPV1", "mdsZFR", "mdsOBR", "mdsZRG"})
    @SuppressWarnings("unchecked")
    public List<Object[]> findMdsResultResultDataByDemographicNoAndLabNo(Integer demographicNo, Integer labNo) {
        if (demographicNo == null || labNo == null) {
            return List.of();
        }
        String sql = "SELECT pt.lab_no, MAX(msh.messageConID), plr.status, "
                + "MAX(pid.patientName), MAX(pid.healthNumber), MAX(pid.sex), "
                + "MAX(zfr.abnormalFlag), MAX(msh.dateTime), MAX(obr.quantityTiming), "
                + "MAX(pv1.refDoctor), MIN(zfr.reportFormStatus), MAX(zrg.reportGroupDesc) "
                + "FROM patientLabRouting pt "
                + "LEFT JOIN providerLabRouting plr ON plr.lab_no = pt.lab_no AND plr.lab_type = 'MDS' "
                + "LEFT JOIN mdsMSH msh ON msh.segmentID = pt.lab_no "
                + "LEFT JOIN mdsPID pid ON pid.segmentID = pt.lab_no "
                + "LEFT JOIN mdsPV1 pv1 ON pv1.segmentID = pt.lab_no "
                + "LEFT JOIN mdsZFR zfr ON zfr.segmentID = pt.lab_no "
                + "LEFT JOIN mdsOBR obr ON obr.segmentID = pt.lab_no "
                + "LEFT JOIN mdsZRG zrg ON zrg.segmentID = pt.lab_no "
                + "WHERE pt.lab_type = 'MDS' AND pt.demographic_no = :demographicNo AND pt.lab_no = :labNo "
                + "GROUP BY pt.lab_no, plr.id, plr.status";
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter("demographicNo", demographicNo);
        query.setParameter("labNo", labNo);
        return query.getResultList();
    }

    @Override
    @NativeSql({"patientLabRouting", "mdsMSH", "mdsPID", "mdsPV1", "mdsZFR", "mdsOBR", "mdsZRG"})
    @SuppressWarnings("unchecked")
    public List<Object[]> findMdsResultResultDataByDemoId(String demographicNo) {
        Integer parsedDemoNo = parsePositiveInt(demographicNo);
        if (parsedDemoNo == null) {
            return List.of();
        }
        String sql = "SELECT pt.lab_no, MAX(msh.messageConID), "
                + "MAX(pid.patientName), MAX(pid.healthNumber), MAX(pid.sex), "
                + "MAX(zfr.abnormalFlag), MAX(msh.dateTime), MAX(obr.quantityTiming), "
                + "MAX(pv1.refDoctor), MIN(zfr.reportFormStatus), MAX(zrg.reportGroupDesc) "
                + "FROM patientLabRouting pt "
                + "LEFT JOIN mdsMSH msh ON msh.segmentID = pt.lab_no "
                + "LEFT JOIN mdsPID pid ON pid.segmentID = pt.lab_no "
                + "LEFT JOIN mdsPV1 pv1 ON pv1.segmentID = pt.lab_no "
                + "LEFT JOIN mdsZFR zfr ON zfr.segmentID = pt.lab_no "
                + "LEFT JOIN mdsOBR obr ON obr.segmentID = pt.lab_no "
                + "LEFT JOIN mdsZRG zrg ON zrg.segmentID = pt.lab_no "
                + "WHERE pt.lab_type = 'MDS' AND pt.demographic_no = :demographicNo "
                + "GROUP BY pt.lab_no ORDER BY pt.lab_no DESC";
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter("demographicNo", parsedDemoNo);
        return query.getResultList();
    }

    private static Integer parsePositiveInt(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || !trimmed.matches("[1-9][0-9]{0,9}")) {
            return null;
        }
        try {
            int value = Integer.parseInt(trimmed);
            return value > 0 ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
