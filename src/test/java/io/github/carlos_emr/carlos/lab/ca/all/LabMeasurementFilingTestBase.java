/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.ca.all;

import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.LabMeasurementFilingQueueDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Owns the report rows and measurements committed outside the Spring test transaction. */
abstract class LabMeasurementFilingTestBase extends CarlosTestBase {
    private static final AtomicInteger NEXT_LAB_NUMBER = new AtomicInteger(7_300_000);
    private final Set<Integer> reports = ConcurrentHashMap.newKeySet();
    private final Set<Integer> storedMessages = ConcurrentHashMap.newKeySet();

    @Autowired
    protected PlatformTransactionManager transactions;
    @Autowired
    protected ProviderLabRoutingDao routingLocks;
    @Autowired
    protected PatientLabRoutingDao patientRoutings;
    @Autowired
    protected LabMeasurementFilingQueueDao filingQueue;
    @PersistenceContext(unitName = "entityManagerFactory")
    protected EntityManager entityManager;

    protected abstract int fixturePatient();

    @BeforeEach
    void prepareRoutingLockTable() {
        // Hibernate's generated test schema does not include this migration-owned table.
        var setup = new TransactionTemplate(transactions);
        setup.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        setup.executeWithoutResult(status -> entityManager.createNativeQuery(
                "CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)").executeUpdate());
    }

    protected int storedReport(String accession) {
        return storedReport(accession, fixturePatient());
    }

    protected int storedReport(String accession, int patient) {
        return new TransactionTemplate(transactions).execute(status -> persistReport(accession, patient).getLabNumber());
    }

    protected Hl7TextInfo persistReport(String accession) {
        return persistReport(accession, fixturePatient());
    }

    private Hl7TextInfo persistReport(String accession, int patient) {
        return persistReport(accession, patient, NEXT_LAB_NUMBER.incrementAndGet());
    }

    /** The packaged filing queue references the stored message created by the upload transaction. */
    protected Hl7TextInfo persistUploadedReport(String accession) {
        var message = new Hl7TextMessage();
        message.setType("HL7");
        message.setServiceName("FAKE-CONCURRENT-UPLOAD");
        message.setBase64EncodedeMessage("TVNIfF5+XCZ8RkFLRQ==");
        entityManager.persist(message);
        storedMessages.add(message.getId());
        return persistReport(accession, fixturePatient(), message.getId());
    }

    private Hl7TextInfo persistReport(String accession, int patient, int labNumber) {
        Hl7TextInfo info = new Hl7TextInfo();
        info.setLabNumber(labNumber);
        reports.add(info.getLabNumber());
        info.setAccessionNumber(accession);
        info.setFirstName("FAKE");
        info.setLastName("FAKE");
        info.setObrDate("2026-11-27 12:00:00");
        info.setReportStatus("F");
        info.setFinalResultCount(0);
        hibernateTemplate.save(info);
        var routing = new PatientLabRouting();
        routing.setLabNo(info.getLabNumber());
        routing.setLabType(PatientLabRoutingDao.HL7);
        routing.setDemographicNo(patient);
        entityManager.persist(routing);
        hibernateTemplate.flush();
        return info;
    }

    @AfterEach
    void removeCommittedFilings() {
        removeFilings(reports);
    }

    final void removeFilings(Set<Integer> labNumbers) {
        if (labNumbers.isEmpty()) return;
        TransactionTemplate cleanup = new TransactionTemplate(transactions);
        cleanup.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        cleanup.executeWithoutResult(status -> {
            // The lab_no extension also identifies the original ID after a correction archives its measurement.
            List<Integer> ids = entityManager.createQuery(
                            "select distinct e.measurementId from MeasurementsExt e where e.keyVal='lab_no' and e.val in :labs",
                            Integer.class)
                    .setParameter("labs", labNumbers.stream().map(String::valueOf).toList()).getResultList();
            if (!ids.isEmpty()) {
                entityManager.createQuery("delete from MeasurementsExt e where e.measurementId in :ids")
                        .setParameter("ids", ids).executeUpdate();
                entityManager.createQuery("delete from Measurement m where m.id in :ids")
                        .setParameter("ids", ids).executeUpdate();
                entityManager.createQuery("delete from MeasurementsDeleted d where d.originalId in :ids")
                        .setParameter("ids", ids).executeUpdate();
            }
            entityManager.createQuery("delete from Hl7TextInfo h where h.labNumber in :labs")
                    .setParameter("labs", labNumbers).executeUpdate();
            entityManager.createQuery("delete from PatientLabRouting r where r.labNo in :labs and r.labType='HL7'")
                    .setParameter("labs", labNumbers).executeUpdate();
            entityManager.createQuery("delete from PendingLabMeasurementFiling p where p.labNo in :labs")
                    .setParameter("labs", labNumbers).executeUpdate();
            entityManager.createNativeQuery("delete from providerLabRoutingLock where lab_no in (:labs)")
                    .setParameter("labs", labNumbers).executeUpdate();
            if (!storedMessages.isEmpty()) {
                entityManager.createQuery("delete from Hl7TextMessage m where m.id in :owned and m.id in :labs")
                        .setParameter("owned", storedMessages).setParameter("labs", labNumbers).executeUpdate();
            }
        });
    }
}
