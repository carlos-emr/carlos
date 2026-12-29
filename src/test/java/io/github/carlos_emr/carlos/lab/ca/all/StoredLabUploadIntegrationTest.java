/**
 * Copyright (c) 2026. CARLOS EMR Project Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 * <p>
 * CARLOS EMR Project: https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.lab.ca.all;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoChainLockDao;

/** Two real source messages and their filing queue foreign keys on the packaged provincial schemas. */
@Tag("integration")
@Tag("service")
@Tag("lab")
class StoredLabUploadIntegrationTest extends ConcurrentLabUploadTestBase {

    @Autowired
    private Hl7TextInfoChainLockDao locks;

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldFileOnlyTheCorrection_whenTwoStoredMessagesCommitConcurrently() throws Exception {
        List<Integer> labs = verifyConcurrentUploads("ACC-CONC-STORED", this::persistUploadedReport);
        assertStored(labs);
    }

    /** Force the original filing to wait on a correction that has stored both rows but has not committed. */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldReconcileAfterLockWait_whenCorrectionCommitsDuringOriginalFiling() throws Exception {
        String accession = "ACC-STORED-WAIT";
        boolean h2 = usesH2();
        var originalCommitted = new CountDownLatch(1);
        var correctionLocked = new CountDownLatch(1);
        var originalFiled = new CountDownLatch(1);
        var upload = new TransactionTemplate(transactions);
        upload.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        try (var worker = Executors.newSingleThreadExecutor()) {
            var original = worker.submit(() -> {
                try {
                    return LabMeasurementFilingService.executeWithFiling(upload, status -> {
                        int lab = enqueueReport(accession);
                        afterCommit(() -> {
                            originalCommitted.countDown();
                            await(correctionLocked);
                        });
                        return lab;
                    });
                } finally {
                    originalFiled.countDown();
                }
            });
            await(originalCommitted);
            int corrected;
            try {
                corrected = LabMeasurementFilingService.executeWithFiling(upload, status -> {
                    int lab = enqueueReport(accession);
                    assertThat(locks.lockByAccession(accession)).hasSize(2);
                    correctionLocked.countDown();
                    awaitBlockedFiling(h2);
                    // Release the locks, then let the waiting transaction finish before the
                    // fresh correction filing. An H2 waiter can still see only the original.
                    afterCommit(() -> await(originalFiled));
                    return lab;
                });
            } finally {
                correctionLocked.countDown();
            }
            int earlier = original.get(30, TimeUnit.SECONDS);
            assertThat(earlier).isLessThan(corrected);
            assertStored(assertCorrectionFiled(earlier, corrected));
        }
    }

    private int enqueueReport(String accession) {
        int lab = persistUploadedReport(accession).getLabNumber();
        filingService.fileAfterCommit(filing(lab, accession, "v" + lab));
        return lab;
    }

    private void awaitBlockedFiling(boolean h2) {
        String sql = h2
                ? "SELECT COUNT(*) FROM INFORMATION_SCHEMA.SESSIONS WHERE BLOCKER_ID = SESSION_ID()"
                : "SELECT COUNT(*) FROM information_schema.INNODB_LOCK_WAITS w"
                + " JOIN information_schema.INNODB_TRX b ON b.trx_id = w.blocking_trx_id"
                + " WHERE b.trx_mysql_thread_id = CONNECTION_ID()";
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            if (((Number) entityManager.createNativeQuery(sql).getSingleResult()).longValue() > 0) {
                return;
            }
            // InnoDB refreshes this information at most ten times per second.
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(150));
            if (Thread.interrupted()) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Interrupted observing the filing lock");
            }
        }
        throw new AssertionError("No original filing was seen waiting for the correction lock");
    }

    private void assertStored(List<Integer> labs) {
        Long messages = new TransactionTemplate(transactions).execute(status -> entityManager.createQuery(
                        "select count(m) from Hl7TextMessage m where m.id in :labs", Long.class)
                .setParameter("labs", labs).getSingleResult());
        assertThat(messages).as("committed source messages").isEqualTo(2L);
    }
}
