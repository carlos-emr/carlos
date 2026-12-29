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

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Measurement;

/** Real upload transactions and post-commit chart observations shared by the concurrency regressions. */
abstract class ConcurrentLabUploadTestBase extends LabMeasurementFilingTestBase {

    protected static final int PATIENT = 90_201;

    @Autowired
    protected MeasurementDao measurementDao;
    @Autowired
    protected LabMeasurementFilingService filingService;

    @Override
    protected int fixturePatient() {
        return PATIENT;
    }

    protected static LabMeasurementFilingDto filing(int lab, String accession, String value) {
        return filing(lab, accession, value, PATIENT);
    }

    protected static LabMeasurementFilingDto filing(int lab, String accession, String value, int patient) {
        Measurement m = new Measurement();
        m.setType("A1C");
        m.setDemographicId(patient);
        m.setProviderNo("0");
        m.setDataField(value);
        m.setDateObserved(new Date());
        m.setAppointmentNo(0);
        Map<String, String> extensions = new LinkedHashMap<>();
        extensions.put("lab_no", String.valueOf(lab));
        return new LabMeasurementFilingDto(String.valueOf(lab), patient, false, accession, null,
                List.of(new FiledMeasurementDto(m, extensions)));
    }

    /**
     * Inspect the actual JDBC connection in a transaction before starting the upload workers.
     *
     * @return true when H2's snapshot semantics require a post-commit rendezvous
     */
    protected boolean usesH2() {
        return new TransactionTemplate(transactions).execute(status -> entityManager
                .unwrap(org.hibernate.Session.class).doReturningWork(connection ->
                        "H2".equals(connection.getMetaData().getDatabaseProductName())));
    }

    /**
     * Wait for an upload milestone, retaining the interrupt flag when interrupted.
     *
     * @param latch signalled by the other upload
     * @throws AssertionError on interruption or a timeout after 30 seconds
     */
    protected static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(30, TimeUnit.SECONDS)).as("upload rendezvous").isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted waiting for upload", interrupted);
        }
    }

    /**
     * Register a synchronization inside the active upload transaction.
     *
     * @param action runs only on commit, before executeWithFiling dispatches the queued filing
     */
    protected static void afterCommit(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    /**
     * Runs two uploads for the same patient and accession in independent READ_COMMITTED transactions.
     * Both store their reports before either commits. After filing finishes, the earlier report must
     * have no measurements, the correction must have exactly its new value, and neither may be queued.
     *
     * @param accession the synthetic accession shared by both uploads
     * @param storeReport creates the report in the calling upload transaction
     * @return both committed report numbers, earlier first
     * @throws Exception if a worker fails or waiting for its upload is interrupted or times out
     */
    protected List<Integer> verifyConcurrentUploads(String accession, Function<String, Hl7TextInfo> storeReport) throws Exception {
        CountDownLatch bothStored = new CountDownLatch(2);
        // H2 fixes the snapshot before a locking read waits. Start its two concurrent filings
        // with both reports committed. Keep the uncoordinated MariaDB schedule, and exercise
        // a real pre-commit lock wait separately on both engines (#6947).
        CountDownLatch bothCommitted = usesH2() ? new CountDownLatch(2) : null;
        int[] labs = new int[2];
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> uploads = new java.util.ArrayList<>();
            for (int i = 0; i < 2; i++) {
                final int index = i;
                uploads.add(threads.submit(() -> {
                    TransactionTemplate upload = new TransactionTemplate(transactions);
                    upload.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                    upload.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
                    return LabMeasurementFilingService.executeWithFiling(upload, status -> {
                        Hl7TextInfo info = storeReport.apply(accession);
                        labs[index] = info.getLabNumber();
                        bothStored.countDown();
                        await(bothStored);
                        if (bothCommitted != null) {
                            afterCommit(() -> {
                                bothCommitted.countDown();
                                await(bothCommitted);
                            });
                        }
                        // Resolve only reports visible to the filing transaction after this upload commits.
                        filingService.fileAfterCommit(filing(info.getLabNumber(), accession, "v" + info.getLabNumber()));
                        return info.getLabNumber();
                    });
                }));
            }
            // No deadlock and no rollback of either upload: both complete.
            for (Future<Integer> upload : uploads) {
                upload.get(60, TimeUnit.SECONDS);
            }
        } finally {
            threads.shutdownNow();
            threads.close();
        }

        int low = Math.min(labs[0], labs[1]);
        int high = Math.max(labs[0], labs[1]);
        return assertCorrectionFiled(low, high);
    }

    /**
     * Read committed chart and queue state in a new transaction. Call outside a transaction
     * once both uploads have returned.
     *
     * @param low original report that must have no active measurements
     * @param high correction that must have exactly its own value
     * @return the ordered report IDs after verifying neither report is queued
     */
    protected List<Integer> assertCorrectionFiled(int low, int high) {
        List<Integer> reports = List.of(low, high);
        record FilingState(int earlierMeasurements, List<String> correctedValues, List<Integer> queuedReports) {}
        FilingState state = new TransactionTemplate(transactions).execute(status -> new FilingState(
                measurementDao.findByValue("lab_no", String.valueOf(low)).size(),
                measurementDao.findByValue("lab_no", String.valueOf(high)).stream().map(Measurement::getDataField).toList(),
                entityManager.createQuery(
                                "select p.labNo from PendingLabMeasurementFiling p where p.labNo in :labs order by p.labNo",
                                Integer.class)
                        .setParameter("labs", reports).getResultList()));
        assertThat(state).as("filing state after both uploads returned")
                .isEqualTo(new FilingState(0, List.of("v" + high), List.of()));
        return reports;
    }
}
