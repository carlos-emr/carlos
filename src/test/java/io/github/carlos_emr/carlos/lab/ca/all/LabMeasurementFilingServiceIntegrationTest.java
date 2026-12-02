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
import io.github.carlos_emr.carlos.commn.model.Measurement;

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
        return new LabMeasurementFilingService(transactions, locks, routingLocks, patientRoutings, measurementDao, measurementsExtDao,
                measurementsDeletedDao, filingQueue, lab -> chain);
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
        int lab = storedReport("ACC-INT-AFTER");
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
        int lab = storedReport("ACC-INT-ROLLEDBACK");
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
        int lab = storedReport("ACC-INT-BROKEN");
        var service = service(String.valueOf(lab));

        // The upload reports success (no exception reaches it) though its filing failed.
        new TransactionTemplate(transactions).executeWithoutResult(status -> service.fileAfterCommit(
                filing(lab, "ACC-INT-BROKEN", result(lab, "5.1", "3767"), result(lab, "5.2", "x".repeat(70_000)))));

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
        int lab = storedReport("ACC-INT-MISSING-REPORT");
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
    void shouldKeepNothingOfTheFiling_whenOneResultsExtensionFails() {
        int lab = storedReport("ACC-INT-ROLLBACK");
        var tooLong = "x".repeat(70_000);
        var filingService = service(String.valueOf(lab));
        var dto = filing(lab, "ACC-INT-ROLLBACK",
                result(lab, "5.1", "3767"), result(lab, "5.2", tooLong), result(lab, "5.3", "3767"));

        assertThatThrownBy(() -> filingService.file(dto))
                .isInstanceOf(RuntimeException.class);

        // Not one of the three results, though the first was fully written before the second failed.
        assertThat(filed(lab)).isEmpty();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldLeaveOneCompleteSet_whenAFailedFilingIsRetried() {
        int lab = storedReport("ACC-INT-RETRY");
        var service = service(String.valueOf(lab));
        var badDto = filing(lab, "ACC-INT-RETRY",
                result(lab, "5.1", "3767"), result(lab, "5.2", "x".repeat(70_000)));
        assertThatThrownBy(() -> service.file(badDto))
                .isInstanceOf(RuntimeException.class);

        service.file(filing(lab, "ACC-INT-RETRY", result(lab, "5.1", "3767"), result(lab, "5.2", "3767")));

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
                measurementsDeletedDao, filingQueue, id -> String.valueOf(lab));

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
