/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.ca.all;

import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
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

    @Autowired
    protected PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "entityManagerFactory")
    protected EntityManager entityManager;

    protected int storedReport(String accession) {
        return new TransactionTemplate(transactions).execute(status -> persistReport(accession).getLabNumber());
    }

    protected Hl7TextInfo persistReport(String accession) {
        Hl7TextInfo info = new Hl7TextInfo();
        info.setLabNumber(NEXT_LAB_NUMBER.incrementAndGet());
        reports.add(info.getLabNumber());
        info.setAccessionNumber(accession);
        info.setFirstName("FAKE");
        info.setLastName("FAKE");
        info.setObrDate("2026-11-27 12:00:00");
        info.setReportStatus("F");
        info.setFinalResultCount(0);
        hibernateTemplate.save(info);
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
        });
    }
}
