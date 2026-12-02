/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.model.PendingLabMeasurementFiling;

/** Durable handoff between the lab upload and its separate chart filing transaction. */
@Repository
public class LabMeasurementFilingQueueDao extends AbstractDaoImpl<PendingLabMeasurementFiling> {
    public LabMeasurementFilingQueueDao() {
        super(PendingLabMeasurementFiling.class);
    }

    @NativeSql({"labMeasurementFilingQueue"})
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(int labNo, Integer patient) {
        entityManager.createNativeQuery("INSERT INTO labMeasurementFilingQueue (lab_no, patient_no) VALUES (?1, ?2) "
                        + "ON DUPLICATE KEY UPDATE patient_no=?2")
                .setParameter(1, labNo)
                .setParameter(2, patient == null ? 0 : patient)
                .executeUpdate();
    }

    /** Call under the report's filing locks. Rollback restores the entry if filing fails. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean complete(int labNo, Integer patient) {
        return entityManager.createQuery("delete from PendingLabMeasurementFiling p "
                        + "where p.labNo = :lab and p.patientNo = :patient")
                .setParameter("lab", labNo)
                .setParameter("patient", patient == null ? 0 : patient)
                .executeUpdate() == 1;
    }

    public List<PendingLabMeasurementFiling> pendingAfter(int labNo, int limit) {
        return entityManager.createQuery("from PendingLabMeasurementFiling p where p.labNo > :lab order by p.labNo",
                        PendingLabMeasurementFiling.class)
                .setParameter("lab", labNo)
                .setMaxResults(limit)
                .getResultList();
    }
}
