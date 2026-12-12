/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

import jakarta.persistence.LockModeType;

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

    @FunctionalInterface
    public interface RehearsalWork<T> {
        T execute(io.github.carlos_emr.carlos.temporal.TemporalPilotDao dao) throws java.sql.SQLException;
    }

    /** Run evidence writes on the very same physical transaction as the upload or filing. */
    @Transactional(propagation = Propagation.MANDATORY)
    public <T> T rehearsal(RehearsalWork<T> work) {
        entityManager.flush();
        return entityManager.unwrap(org.hibernate.Session.class).doReturningWork(connection ->
                work.execute(new io.github.carlos_emr.carlos.temporal.TemporalPilotDao(connection,
                        io.github.carlos_emr.carlos.temporal.TemporalRehearsal.configured())));
    }

    @NativeSql({"labMeasurementFilingQueue"})
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(int labNo, Integer patient) {
        entityManager.createNativeQuery("INSERT INTO labMeasurementFilingQueue "
                        + "(lab_no, patient_no, lastUpdateUser, lastUpdateDate) VALUES (?1, ?2, 'system', CURRENT_TIMESTAMP) "
                        + "ON DUPLICATE KEY UPDATE patient_no=?2, next_attempt_at=NULL, "
                        + "lastUpdateUser='system', lastUpdateDate=CURRENT_TIMESTAMP")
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

    /** Prunes a pending row if the uploaded report no longer has its information record. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean discardIfReportInfoMissing(int labNo, Integer patient) {
        return entityManager.createQuery("delete from PendingLabMeasurementFiling p "
                        + "where p.labNo = :lab and p.patientNo = :patient "
                        + "and not exists (select h.id from Hl7TextInfo h where h.labNumber = :lab)")
                .setParameter("lab", labNo)
                .setParameter("patient", patient == null ? 0 : patient)
                .executeUpdate() == 1;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean deferAfterFailure(int labNo, Integer patient, Instant now, Instant retryAt) {
        var filing = entityManager.find(PendingLabMeasurementFiling.class, labNo, LockModeType.PESSIMISTIC_WRITE);
        return filing != null && Objects.equals(patient, filing.getPatient()) && filing.deferUntil(now, retryAt);
    }

    public int highestQueuedLabNo() {
        return entityManager.createQuery("select coalesce(max(p.labNo), 0) from PendingLabMeasurementFiling p", Integer.class)
                .getSingleResult();
    }

    public List<PendingLabMeasurementFiling> pendingAfter(int labNo, Instant now, int limit) {
        return entityManager.createQuery("from PendingLabMeasurementFiling p where p.labNo > :lab "
                        + "and (p.nextAttemptAt is null or p.nextAttemptAt <= :now) order by p.labNo",
                        PendingLabMeasurementFiling.class)
                .setParameter("lab", labNo)
                .setParameter("now", now)
                .setMaxResults(limit)
                .getResultList();
    }
}
