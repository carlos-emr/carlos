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

import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import java.util.List;

import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clean-room JPA repository implementation of {@link ProviderLabRoutingDao}.
 *
 * @since 2026-12-18
 */
@Repository
@Transactional
public class JpaProviderLabRoutingDao extends AbstractDaoImpl<ProviderLabRoutingModel> implements ProviderLabRoutingDao {

    public JpaProviderLabRoutingDao() {
        super(ProviderLabRoutingModel.class);
    }

    @Override
    @NativeSql({"providerLabRoutingLock"})
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockRoutingReport(int labNo) {
        Query query = entityManager.createNativeQuery(
                "INSERT INTO providerLabRoutingLock (lab_no) VALUES (?1) "
                        + "ON DUPLICATE KEY UPDATE lab_no = VALUES(lab_no)");
        query.setParameter(1, labNo);
        query.executeUpdate();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<ProviderLabRoutingModel> findRoutingForUpdate(int labNo, String labType, String providerNo) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT x FROM ProviderLabRoutingModel x "
                        + "WHERE x.labNo = ?1 AND x.labType = ?2 AND x.providerNo = ?3",
                ProviderLabRoutingModel.class);
        query.setParameter(1, labNo);
        query.setParameter(2, labType);
        query.setParameter(3, providerNo);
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
        Query query = entityManager.createQuery(
                "UPDATE ProviderLabRoutingModel x SET x.status = ?4 "
                        + "WHERE x.labNo = ?1 AND x.labType = ?2 AND x.providerNo = ?3 AND x.status = 'N'");
        query.setParameter(1, labNo);
        query.setParameter(2, labType);
        query.setParameter(3, providerNo);
        query.setParameter(4, String.valueOf(status));
        return query.executeUpdate();
    }

    @Override
    public List<ProviderLabRoutingModel> findByLabNoAndLabTypeAndProviderNo(
            int labNo, String labType, String providerNo) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT x FROM ProviderLabRoutingModel x "
                        + "WHERE x.labNo = ?1 AND x.labType = ?2 AND x.providerNo = ?3",
                ProviderLabRoutingModel.class);
        query.setParameter(1, labNo);
        query.setParameter(2, labType);
        query.setParameter(3, providerNo);
        return query.getResultList();
    }

    @Override
    public List<ProviderLabRoutingModel> getProviderLabRoutingDocuments(Integer labNo) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT x FROM ProviderLabRoutingModel x WHERE x.labNo = ?1 AND x.labType = 'DOC'",
                ProviderLabRoutingModel.class);
        query.setParameter(1, labNo);
        return query.getResultList();
    }

    @Override
    public List<ProviderLabRoutingModel> getProviderLabRoutingForLabProviderType(
            Integer labNo, String providerNo, String labType) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT x FROM ProviderLabRoutingModel x "
                        + "WHERE x.labNo = ?1 AND x.labType = ?2 AND x.providerNo = ?3",
                ProviderLabRoutingModel.class);
        query.setParameter(1, labNo);
        query.setParameter(2, labType);
        query.setParameter(3, providerNo);
        return query.getResultList();
    }

    @Override
    public List<ProviderLabRoutingModel> getProviderLabRoutingForLabAndType(Integer labNo, String labType) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT x FROM ProviderLabRoutingModel x "
                        + "WHERE x.labNo = ?1 AND x.labType = ?2 AND x.status = 'N'",
                ProviderLabRoutingModel.class);
        query.setParameter(1, labNo);
        query.setParameter(2, labType);
        return query.getResultList();
    }

    @Override
    public List<ProviderLabRoutingModel> findAllLabRoutingByIdandType(Integer labNo, String labType) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT x FROM ProviderLabRoutingModel x WHERE x.labNo = ?1 AND x.labType = ?2",
                ProviderLabRoutingModel.class);
        query.setParameter(1, labNo);
        query.setParameter(2, labType);
        return query.getResultList();
    }

    @Override
    public void updateStatus(Integer labNo, String labType) {
        Query query = entityManager.createQuery(
                "UPDATE ProviderLabRoutingModel x SET x.status = 'N' "
                        + "WHERE x.labNo = ?1 AND x.labType = ?2");
        query.setParameter(1, labNo);
        query.setParameter(2, labType);
        query.executeUpdate();
    }

    @Override
    public ProviderLabRoutingModel findByLabNo(int labNo) {
        Query query = entityManager.createQuery(
                "SELECT x FROM ProviderLabRoutingModel x WHERE x.labNo = ?1");
        query.setParameter(1, labNo);
        return getSingleResultOrNull(query);
    }

    @Override
    public List<ProviderLabRoutingModel> findByLabNoIncludingPotentialDuplicates(int labNo) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT x FROM ProviderLabRoutingModel x WHERE x.labNo = ?1",
                ProviderLabRoutingModel.class);
        query.setParameter(1, labNo);
        return query.getResultList();
    }

    @Override
    public ProviderLabRoutingModel findByLabNoAndLabType(int labNo, String labType) {
        Query query = entityManager.createQuery(
                "SELECT x FROM ProviderLabRoutingModel x WHERE x.labNo = ?1 AND x.labType = ?2");
        query.setParameter(1, labNo);
        query.setParameter(2, labType);
        return getSingleResultOrNull(query);
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Object[]> getProviderLabRoutings(Integer labNo, String labType) {
        Query query = entityManager.createQuery(
                "SELECT p, r FROM Provider p, ProviderLabRoutingModel r "
                        + "WHERE p.providerNo = r.providerNo AND r.labNo = ?1 AND r.labType = ?2");
        query.setParameter(1, labNo);
        query.setParameter(2, labType);
        return query.getResultList();
    }

    @Override
    public List<ProviderLabRoutingModel> findByStatusANDLabNoType(Integer labNo, String labType, String status) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT x FROM ProviderLabRoutingModel x "
                        + "WHERE x.labNo = ?1 AND x.labType = ?2 AND x.status = ?3",
                ProviderLabRoutingModel.class);
        query.setParameter(1, labNo);
        query.setParameter(2, labType);
        query.setParameter(3, status);
        return query.getResultList();
    }

    @Override
    public List<ProviderLabRoutingModel> findByProviderNo(String providerNo, String status) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT x FROM ProviderLabRoutingModel x WHERE x.providerNo = ?1 AND x.status = ?2",
                ProviderLabRoutingModel.class);
        query.setParameter(1, providerNo);
        query.setParameter(2, status);
        return query.getResultList();
    }

    @Override
    public List<ProviderLabRoutingModel> findByLabNoTypeAndStatus(int labId, String labType, String status) {
        TypedQuery<ProviderLabRoutingModel> query = entityManager.createQuery(
                "SELECT x FROM ProviderLabRoutingModel x "
                        + "WHERE x.labNo = ?1 AND x.status = ?2 AND x.labType = ?3",
                ProviderLabRoutingModel.class);
        query.setParameter(1, labId);
        query.setParameter(2, status);
        query.setParameter(3, labType);
        return query.getResultList();
    }

    @Override
    public List<Integer> findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(String docCreator) {
        TypedQuery<Integer> query = entityManager.createQuery(
                "SELECT MAX(r.id) FROM ProviderLabRoutingModel r, Document d "
                        + "WHERE d.documentNo = r.labNo "
                        + "AND d.doccreator = :docCreator "
                        + "AND r.providerNo <> '0' "
                        + "AND r.providerNo <> '-1' "
                        + "AND r.providerNo IS NOT NULL "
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
                        + "WHERE p.providerNo = r.providerNo AND r.id = ?1");
        query.setParameter(1, id);
        return query.getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Object[]> findProviderAndLabRoutingByIdAndLabType(Integer id, String labType) {
        Query query = entityManager.createQuery(
                "SELECT p, r FROM Provider p, ProviderLabRoutingModel r "
                        + "WHERE p.providerNo = r.providerNo AND r.labNo = ?1 AND r.labType = ?2");
        query.setParameter(1, id);
        query.setParameter(2, labType);
        return query.getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    @NativeSql({"providerLabRouting", "mdsMSH", "mdsPID", "mdsPV1", "mdsZFR", "mdsOBR", "mdsZRG"})
    public List<Object[]> findMdsResultResultDataByManyThings(
            String status,
            String providerNo,
            String patientLastName,
            String patientFirstName,
            String patientHealthNumber) {
        String sql = "SELECT msh.segmentID, "
                + "MAX(msh.messageConID) AS accessionNum, "
                + "MAX(plr.status) AS plrStatus, "
                + "MAX(pid.patientName) AS patientName, "
                + "MAX(pid.healthNumber) AS healthNumber, "
                + "MAX(pid.sex) AS sex, "
                + "MAX(zfr.abnormalFlag) AS abnormalFlag, "
                + "MAX(msh.dateTime) AS dateTime, "
                + "MAX(obr.quantityTiming) AS quantityTiming, "
                + "MAX(pv1.refDoctor) AS refDoctor, "
                + "MIN(zfr.reportFormStatus) AS reportFormStatus, "
                + "MAX(zrg.reportGroupDesc) AS reportGroupDesc "
                + "FROM providerLabRouting plr "
                + "INNER JOIN mdsMSH msh ON msh.segmentID = plr.lab_no "
                + "INNER JOIN mdsPID pid ON pid.segmentID = msh.segmentID "
                + "INNER JOIN mdsPV1 pv1 ON pv1.segmentID = msh.segmentID "
                + "INNER JOIN mdsZFR zfr ON zfr.segmentID = msh.segmentID "
                + "INNER JOIN mdsOBR obr ON obr.segmentID = msh.segmentID "
                + "INNER JOIN mdsZRG zrg ON zrg.segmentID = msh.segmentID "
                + "WHERE plr.lab_type = 'MDS' "
                + "AND plr.status LIKE ?1 "
                + "AND plr.provider_no LIKE ?2 "
                + "AND pid.patientName LIKE ?3 "
                + "AND pid.healthNumber LIKE ?4 "
                + "GROUP BY msh.segmentID";

        String statusPattern = "%" + StringUtils.defaultString(status) + "%";
        String providerPattern = StringUtils.isEmpty(providerNo) ? "%" : providerNo;
        String namePattern = StringUtils.defaultString(patientLastName)
                + "%^"
                + StringUtils.defaultString(patientFirstName)
                + "%^%";
        String healthPattern = "%" + StringUtils.defaultString(patientHealthNumber) + "%";

        Query query = entityManager.createNativeQuery(sql);
        query.setParameter(1, statusPattern);
        query.setParameter(2, providerPattern);
        query.setParameter(3, namePattern);
        query.setParameter(4, healthPattern);
        return query.getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    @NativeSql({"patientLabRouting", "mdsMSH", "mdsPID", "mdsPV1", "mdsZFR", "mdsOBR", "mdsZRG"})
    public List<Object[]> findMdsResultResultDataByDemographicNoAndLabNo(Integer demographicNo, Integer labNo) {
        String sql = "SELECT msh.segmentID, "
                + "MAX(msh.messageConID) AS accessionNum, "
                + "MAX(plr.status) AS plrStatus, "
                + "MAX(pid.patientName) AS patientName, "
                + "MAX(pid.healthNumber) AS healthNumber, "
                + "MAX(pid.sex) AS sex, "
                + "MAX(zfr.abnormalFlag) AS abnormalFlag, "
                + "MAX(msh.dateTime) AS dateTime, "
                + "MAX(obr.quantityTiming) AS quantityTiming, "
                + "MAX(pv1.refDoctor) AS refDoctor, "
                + "MIN(zfr.reportFormStatus) AS reportFormStatus, "
                + "MAX(zrg.reportGroupDesc) AS reportGroupDesc "
                + "FROM patientLabRouting pat "
                + "INNER JOIN mdsMSH msh ON msh.segmentID = pat.lab_no "
                + "LEFT JOIN providerLabRouting plr ON plr.lab_no = msh.segmentID AND plr.lab_type = 'MDS' "
                + "INNER JOIN mdsPID pid ON pid.segmentID = msh.segmentID "
                + "INNER JOIN mdsPV1 pv1 ON pv1.segmentID = msh.segmentID "
                + "INNER JOIN mdsZFR zfr ON zfr.segmentID = msh.segmentID "
                + "INNER JOIN mdsOBR obr ON obr.segmentID = msh.segmentID "
                + "INNER JOIN mdsZRG zrg ON zrg.segmentID = msh.segmentID "
                + "WHERE pat.lab_type = 'MDS' "
                + "AND pat.demographic_no = ?1 "
                + "AND msh.segmentID = ?2 "
                + "GROUP BY msh.segmentID";

        Query query = entityManager.createNativeQuery(sql);
        query.setParameter(1, demographicNo);
        query.setParameter(2, labNo);
        return query.getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    @NativeSql({"patientLabRouting", "mdsMSH", "mdsPID", "mdsPV1", "mdsZFR", "mdsOBR", "mdsZRG"})
    public List<Object[]> findMdsResultResultDataByDemoId(String demographicNo) {
        String sql = "SELECT msh.segmentID, "
                + "MAX(msh.messageConID) AS accessionNum, "
                + "MAX(pid.patientName) AS patientName, "
                + "MAX(pid.healthNumber) AS healthNumber, "
                + "MAX(pid.sex) AS sex, "
                + "MAX(zfr.abnormalFlag) AS abnormalFlag, "
                + "MAX(msh.dateTime) AS dateTime, "
                + "MAX(obr.quantityTiming) AS quantityTiming, "
                + "MAX(pv1.refDoctor) AS refDoctor, "
                + "MIN(zfr.reportFormStatus) AS reportFormStatus, "
                + "MAX(zrg.reportGroupDesc) AS reportGroupDesc "
                + "FROM patientLabRouting pat "
                + "INNER JOIN mdsMSH msh ON msh.segmentID = pat.lab_no "
                + "INNER JOIN mdsPID pid ON pid.segmentID = msh.segmentID "
                + "INNER JOIN mdsPV1 pv1 ON pv1.segmentID = msh.segmentID "
                + "INNER JOIN mdsZFR zfr ON zfr.segmentID = msh.segmentID "
                + "INNER JOIN mdsOBR obr ON obr.segmentID = msh.segmentID "
                + "INNER JOIN mdsZRG zrg ON zrg.segmentID = msh.segmentID "
                + "WHERE pat.lab_type = 'MDS' "
                + "AND pat.demographic_no = ?1 "
                + "GROUP BY msh.segmentID";

        Query query = entityManager.createNativeQuery(sql);
        query.setParameter(1, demographicNo);
        return query.getResultList();
    }
}
