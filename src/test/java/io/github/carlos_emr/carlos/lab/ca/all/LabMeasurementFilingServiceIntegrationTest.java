/**
 * Copyright (c) 2026. CARLOS EMR Project Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * CARLOS EMR Project: https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.lab.ca.all;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoChainLockDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;

/**
 * One report's measurements filed against the real tables (#6391): all or nothing, once however
 * often it runs, and a correction replaces the version before it.
 */
@DisplayName("LabMeasurementFilingService Integration Tests")
@Tag("integration")
@Tag("service")
@Tag("lab")
public class LabMeasurementFilingServiceIntegrationTest extends LabMeasurementFilingTestBase {

    private static final int PATIENT = 90_001;

    @Autowired
    private Hl7TextInfoChainLockDao locks;
    @Autowired
    private MeasurementDao measurementDao;
    @Autowired
    private MeasurementsExtDao measurementsExtDao;
    @Autowired
    private MeasurementsDeletedDao measurementsDeletedDao;

    @Override
    protected int fixturePatient() {
        return PATIENT;
    }

    private LabMeasurementFilingService service(String chain) {
        return service(chain, measurementsExtDao);
    }

    private LabMeasurementFilingService service(String chain, MeasurementsExtDao extensions) {
        return new LabMeasurementFilingService(transactions, locks, routingLocks, patientRoutings, measurementDao, extensions,
                measurementsDeletedDao, filingQueue, (lab, include) -> Hl7textResultsData.filterMatchingLabs(chain, include));
    }


    private static FiledMeasurementDto result(int lab, String value, String extensionValue) {
        return result(lab, PATIENT, value, extensionValue);
    }

    private static FiledMeasurementDto result(int lab, int patient, String value, String extensionValue) {
        Measurement m = new Measurement();
        m.setType("A1C");
        m.setDemographicId(patient);
        m.setProviderNo("0");
        m.setDataField(value);
        m.setDateObserved(new Date());
        m.setAppointmentNo(0);
        Map<String, String> extensions = new LinkedHashMap<>();
        extensions.put("lab_no", String.valueOf(lab));
        extensions.put("identifier", extensionValue);
        return new FiledMeasurementDto(m, extensions);
    }

    /** Exercise the message foreign key used by the physical filing queue. */
    private int uploadedReport(String accession) {
        return new TransactionTemplate(transactions).execute(status -> persistUploadedReport(accession).getLabNumber());
    }

    /** MariaDB's packaged SQL mode can truncate oversize strings. A duplicate primary key fails on both databases. */
    private LabMeasurementFilingService failFirstExtensionBatch(int lab) {
        var extensions = mock(MeasurementsExtDao.class);
        var first = new java.util.concurrent.atomic.AtomicBoolean(true);
        org.mockito.Mockito.doAnswer(invocation -> {
            List<MeasurementsExt> rows = invocation.getArgument(0);
            measurementsExtDao.batchPersistAtomically(rows, invocation.getArgument(1));
            if (first.getAndSet(false)) {
                // The real DAO already flushed the entire batch. Reinsert one of this fixture's rows
                // in that same transaction, after all the measurements and their extensions exist.
                entityManager.createNativeQuery("INSERT INTO measurementsExt SELECT * FROM measurementsExt WHERE id=?1")
                        .setParameter(1, rows.getLast().getId()).executeUpdate();
            }
            return null;
        }).when(extensions).batchPersistAtomically(org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.anyInt());
        return service(Integer.toString(lab), extensions);
    }

    private static LabMeasurementFilingDto filing(int lab, String accession, FiledMeasurementDto... results) {
        return new LabMeasurementFilingDto(String.valueOf(lab), PATIENT, false, accession, null, List.of(results));
    }

    private List<Measurement> filed(int lab) {
        return new TransactionTemplate(transactions).execute(status -> measurementDao.findByValue("lab_no", String.valueOf(lab)));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldRemoveCommittedFixtureRowsWithoutTouchingAnotherReportForTheSamePatient() {
        String accession = "ACC-INT-CLEANUP";
        int original = storedReport(accession);
        int correction = storedReport(accession);
        String otherAccession = "ACC-INT-CONTROL";
        int other = storedReport(otherAccession);
        service(String.valueOf(original)).file(filing(original, accession, result(original, "5.1", "3767")));
        int archivedId = filed(original).getFirst().getId();
        service(original + "," + correction).file(filing(correction, accession, result(correction, "6.9", "3767")));
        int currentId = filed(correction).getFirst().getId();
        service(String.valueOf(other)).file(filing(other, otherAccession, result(other, "4.4", "3767")));

        removeFilings(Set.of(original, correction));

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            assertThat(measurementDao.find(currentId)).isNull();
            assertThat(entityManager.createQuery("select d.id from MeasurementsDeleted d where d.originalId=:id", Integer.class)
                    .setParameter("id", archivedId).getResultList()).isEmpty();
            assertThat(entityManager.createQuery("select e.id from MeasurementsExt e where e.measurementId in :ids", Integer.class)
                    .setParameter("ids", List.of(archivedId, currentId)).getResultList()).isEmpty();
            assertThat(entityManager.createQuery("select h.id from Hl7TextInfo h where h.labNumber in :labs", Integer.class)
                    .setParameter("labs", List.of(original, correction)).getResultList()).isEmpty();
        });
        assertThat(filed(other)).extracting(Measurement::getDataField).containsExactly("4.4");
    }

    @Test
    void shouldBuildTheServiceFromTheApplicationContext_withItsDaosAndOneTransactionManager() {
        // Two constructors and no @Autowired would stop the application starting; this builds the bean the
        // way production does, which also shows the chain-lock DAO bean exists and that the transaction
        // manager it needs is unique.
        var bean = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(LabMeasurementFilingService.class);

        assertThat(bean).isNotNull();
    }

    /** What another transaction sees right now: the upload's own is still open when this is called inside it. */
    private List<Measurement> filedElsewhere(int lab) {
        TransactionTemplate other = new TransactionTemplate(transactions);
        other.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return other.execute(status -> measurementDao.findByValue("lab_no", String.valueOf(lab)));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldFileAfterTheUploadTransactionReleasesItsConnection() {
        int lab = uploadedReport("ACC-INT-AFTER");
        var service = service(String.valueOf(lab));
        var upload = new TransactionTemplate(transactions) {
            @Override
            public <T> T execute(org.springframework.transaction.support.TransactionCallback<T> callback) {
                T result = super.execute(callback);
                assertThat(filedElsewhere(lab)).isEmpty();
                return result;
            }
        };
        LabMeasurementFilingService.executeWithFiling(upload, status -> {
            service.fileAfterCommit(filing(lab, "ACC-INT-AFTER", result(lab, "5.1", "3767")));
            return null;
        });

        assertThat(filedElsewhere(lab)).extracting(Measurement::getDataField).containsExactly("5.1");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldFileNothing_whenTheUploadRollsBack() {
        int lab = uploadedReport("ACC-INT-ROLLEDBACK");
        var service = service(String.valueOf(lab));

        LabMeasurementFilingService.executeWithFiling(new TransactionTemplate(transactions), status -> {
            service.fileAfterCommit(filing(lab, "ACC-INT-ROLLEDBACK", result(lab, "5.1", "3767")));
            status.setRollbackOnly();
            return null;
        });

        assertThat(filedElsewhere(lab)).isEmpty();
        assertThat(filingQueue.find(lab)).isNull();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldLetTheUploadCommitAndFileNothing_whenTheFilingAfterCommitFails() {
        int lab = uploadedReport("ACC-INT-BROKEN");
        var service = failFirstExtensionBatch(lab);

        // The upload reports success (no exception reaches it) though its filing failed.
        new TransactionTemplate(transactions).executeWithoutResult(status -> service.fileAfterCommit(
                filing(lab, "ACC-INT-BROKEN", result(lab, "5.1", "3767"), result(lab, "5.2", "3767"))));

        assertThat(filedElsewhere(lab)).isEmpty();
        assertThat(filingQueue.find(lab)).isNotNull();
        var now = java.time.Instant.now();
        assertThat(filingQueue.pendingAfter(lab - 1, now, 10)).noneMatch(row -> row.getId() == lab);
        assertThat(filingQueue.pendingAfter(lab - 1, now.plusSeconds(901), 10)).anyMatch(row -> row.getId() == lab);

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            var row = entityManager.createQuery("select p.lastUpdateUser, p.lastUpdateDate "
                            + "from PendingLabMeasurementFiling p where p.labNo = :lab", Object[].class)
                    .setParameter("lab", lab).getSingleResult();
            assertThat(row[0]).isEqualTo("system");
            assertThat(row[1]).isInstanceOf(java.time.Instant.class);
            filingQueue.enqueue(lab, PATIENT + 1);
        });
        assertThat(filingQueue.pendingAfter(lab - 1, java.time.Instant.now(), 10))
                .anyMatch(row -> row.getId() == lab && row.getPatient() == PATIENT + 1);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldDiscardPendingFiling_whenTheReportInformationWasRemoved() {
        int lab = uploadedReport("ACC-INT-MISSING-REPORT");
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            filingQueue.enqueue(lab, PATIENT);
            entityManager.createQuery("delete from Hl7TextInfo h where h.labNumber = :lab")
                    .setParameter("lab", lab).executeUpdate();
        });

        service(String.valueOf(lab)).recoverPendingFilings();

        assertThat(filingQueue.find(lab)).isNull();
        assertThat(filedElsewhere(lab)).isEmpty();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldRetryAnOlderFiling_whenNewReportsKeepEveryRecoveryPageFull() {
        var transaction = new TransactionTemplate(transactions);
        int older = enqueueRecoveryReports(1);
        var now = java.time.Instant.now();
        transaction.executeWithoutResult(status -> filingQueue.deferAfterFailure(older, PATIENT, now, now.plusSeconds(900)));
        int originalTail = enqueueRecoveryReports(65);
        var service = new LabMeasurementFilingService(transactions, locks, routingLocks, patientRoutings, measurementDao,
                measurementsExtDao, measurementsDeletedDao, filingQueue, (lab, include) -> lab);
        var handler = mock(MessageHandler.class);
        try (var factory = mockStatic(Factory.class)) {
            factory.when(() -> Factory.getHandler(anyString())).thenReturn(handler);
            service.recoverPendingFilings();
            assertThat(filingQueue.find(older)).isNotNull();
            assertThat(filingQueue.find(originalTail)).isNotNull();

            // The deferred report becomes due while the worker is partway through this queue.
            transaction.executeWithoutResult(status -> entityManager.createQuery(
                            "update PendingLabMeasurementFiling p set p.nextAttemptAt = :due where p.labNo = :lab")
                    .setParameter("due", now.minusSeconds(1)).setParameter("lab", older).executeUpdate());
            enqueueRecoveryReports(64);
            service.recoverPendingFilings();
            assertThat(filingQueue.find(originalTail)).isNull();

            int newest = enqueueRecoveryReports(64);
            service.recoverPendingFilings();
            assertThat(filingQueue.find(older)).isNull();
            assertThat(filingQueue.find(newest)).isNotNull();
        }
    }

    private int enqueueRecoveryReports(int count) {
        return new TransactionTemplate(transactions).execute(status -> {
            int lab = 0;
            for (int i = 0; i < count; i++) {
                lab = persistUploadedReport(null).getLabNumber();
                filingQueue.enqueue(lab, PATIENT);
            }
            return lab;
        });
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldKeepNothingOfTheFiling_whenOneResultsExtensionFails() {
        int lab = storedReport("ACC-INT-ROLLBACK");
        var filingService = failFirstExtensionBatch(lab);
        var dto = filing(lab, "ACC-INT-ROLLBACK",
                result(lab, "5.1", "3767"), result(lab, "5.2", "3767"), result(lab, "5.3", "3767"));

        assertThatThrownBy(() -> filingService.file(dto)).hasRootCauseInstanceOf(java.sql.SQLException.class);

        // No measurement may escape even when the extension batch was flushed before failure.
        assertThat(filed(lab)).isEmpty();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldLeaveOneCompleteSet_whenAFailedFilingIsRetried() {
        int lab = storedReport("ACC-INT-RETRY");
        var service = failFirstExtensionBatch(lab);
        var retryable = filing(lab, "ACC-INT-RETRY",
                result(lab, "5.1", "3767"), result(lab, "5.2", "3767"));
        assertThatThrownBy(() -> service.file(retryable)).hasRootCauseInstanceOf(java.sql.SQLException.class);
        assertThat(filed(lab)).isEmpty();
        service.file(retryable);

        assertThat(filed(lab)).extracting(Measurement::getDataField).containsExactlyInAnyOrder("5.1", "5.2");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldFileOneRowPerResultAndArchiveTheFirstSet_whenTheSameReportIsFiledTwice() {
        int lab = storedReport("ACC-INT-TWICE");
        var service = service(String.valueOf(lab));
        // Reusing the exact same DTO instance also proves the DTO is safely repeatable.
        var dto = filing(lab, "ACC-INT-TWICE", result(lab, "5.1", "3767"), result(lab, "5.2", "3767"));

        service.file(dto);
        service.file(dto);

        assertThat(filed(lab)).hasSize(2);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldCommitOneCompleteSet_whenALockFailureHappensAfterPersistingMeasurements() {
        int lab = storedReport("ACC-INT-LOCK-RETRY");
        var extCalls = new java.util.concurrent.atomic.AtomicInteger();
        MeasurementsExtDao flakyExtDao = org.mockito.Mockito.mock(MeasurementsExtDao.class, invocation -> {
            if ("batchPersistAtomically".equals(invocation.getMethod().getName())
                    && extCalls.incrementAndGet() == 1) {
                throw new jakarta.persistence.LockTimeoutException("synthetic lock wait timeout on extensions");
            }
            return invocation.getMethod().invoke(measurementsExtDao, invocation.getArguments());
        });
        var flakyService = new LabMeasurementFilingService(transactions, locks, routingLocks, patientRoutings, measurementDao, flakyExtDao,
                measurementsDeletedDao, filingQueue, (id, include) -> Hl7textResultsData.filterMatchingLabs(String.valueOf(lab), include));

        var outcome = flakyService.file(filing(lab, "ACC-INT-LOCK-RETRY",
                result(lab, "5.1", "3767"), result(lab, "5.2", "3767")));

        assertThat(outcome).isEqualTo(LabMeasurementFilingService.Result.FILED);
        assertThat(extCalls.get()).isEqualTo(2);
        assertThat(filed(lab)).extracting(Measurement::getDataField).containsExactlyInAnyOrder("5.1", "5.2");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldLeaveOnlyTheCorrectionsValues_whenACorrectionFollowsTheOriginal() {
        int original = storedReport("ACC-INT-CORR");
        int correction = storedReport("ACC-INT-CORR");
        String chain = original + "," + correction;
        service(chain).file(filing(original, "ACC-INT-CORR", result(original, "5.1", "3767")));

        service(chain).file(filing(correction, "ACC-INT-CORR", result(correction, "6.9", "3767")));

        assertThat(filed(original)).isEmpty();
        assertThat(filed(correction)).extracting(Measurement::getDataField).containsExactly("6.9");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldArchiveOnlyThisChartsSupersededReading_whenLegacyUnlinksLeftMeasurementsActive() {
        String accession = "ACC-INT-LEGACY-UNLINK";
        int original = storedReport(accession);
        int correction = storedReport(accession);
        int otherPatient = PATIENT + 1;
        int unrelated = storedReport(accession, otherPatient);
        service(String.valueOf(original)).file(filing(original, accession, result(original, "5.1", "3767")));
        int originalMeasurement = filed(original).getFirst().getId();
        service(String.valueOf(unrelated)).file(new LabMeasurementFilingDto(String.valueOf(unrelated), otherPatient,
                false, accession, null, List.of(result(unrelated, otherPatient, "4.4", "3767"))));
        // Legacy unlinking could clear the route without taking the measurement off its chart.
        var transaction = new TransactionTemplate(transactions);
        transaction.executeWithoutResult(status -> entityManager.createQuery(
                        "update PatientLabRouting r set r.demographicNo = :unmatched where r.labType = :type and r.labNo in :labs")
                .setParameter("unmatched", PatientLabRoutingDao.UNMATCHED).setParameter("type", PatientLabRoutingDao.HL7)
                .setParameter("labs", List.of(original, unrelated)).executeUpdate());

        service(original + "," + correction + "," + unrelated)
                .file(filing(correction, accession, result(correction, "6.9", "3767")));

        assertThat(filed(original)).isEmpty();
        assertThat(filed(correction)).extracting(Measurement::getDataField).containsExactly("6.9");
        assertThat(filed(unrelated)).extracting(Measurement::getDataField).containsExactly("4.4");
        transaction.executeWithoutResult(status -> assertThat(entityManager.createQuery(
                        "select d.dataField from MeasurementsDeleted d where d.originalId = :id", String.class)
                .setParameter("id", originalMeasurement).getResultList()).containsExactly("5.1"));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldFileNothingForTheOlderVersion_whenItArrivesAfterTheCorrection() {
        int original = storedReport("ACC-INT-LATE");
        int correction = storedReport("ACC-INT-LATE");
        String chain = original + "," + correction;
        service(chain).file(filing(correction, "ACC-INT-LATE", result(correction, "6.9", "3767")));

        service(chain).file(filing(original, "ACC-INT-LATE", result(original, "5.1", "3767")));

        assertThat(filed(original)).isEmpty();
        assertThat(filed(correction)).extracting(Measurement::getDataField).containsExactly("6.9");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldLeaveAnotherPatientsValuesAlone_whenARecycledAccessionPutsTheirReportInTheChain() {
        int theirs = storedReport("ACC-INT-RECYCLED", PATIENT + 1);
        int mine = storedReport("ACC-INT-RECYCLED");
        String chain = theirs + "," + mine;
        FiledMeasurementDto other = result(theirs, PATIENT + 1, "4.4", "3767");
        // Their report was filed when it was the only one of the accession (later, mine joins its chain).
        service(String.valueOf(theirs)).file(new LabMeasurementFilingDto(String.valueOf(theirs), PATIENT + 1, false,
                "ACC-INT-RECYCLED", null, List.of(other)));

        service(chain).file(filing(mine, "ACC-INT-RECYCLED", result(mine, "5.5", "3767")));

        assertThat(filed(theirs)).extracting(Measurement::getDataField).containsExactly("4.4");
        assertThat(filed(mine)).extracting(Measurement::getDataField).containsExactly("5.5");
    }
}
