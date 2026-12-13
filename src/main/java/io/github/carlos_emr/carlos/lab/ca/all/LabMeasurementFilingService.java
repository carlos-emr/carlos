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

import io.github.carlos_emr.carlos.temporal.TemporalRehearsal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.IntPredicate;

import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoChainLockDao;
import io.github.carlos_emr.carlos.commn.dao.LabMeasurementFilingQueueDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.GDMLHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Files one report's measurements as a single transaction that is serialized per lab chain and
 * can be repeated (#6391).
 *
 * <p><b>Atomic.</b> The archive of the replaced rows, every measurement and every extension are
 * written in one transaction: a failure on any result leaves the chart as it was, and a retry
 * files one complete set.</p>
 *
 * <p><b>Serialized.</b> The filing first locks the report rows of its chain through
 * {@link Hl7TextInfoChainLockDao} (accession, filler order number, its own row), then takes the
 * same routing locks as matching and unlinking for every possible version of the report. It verifies the live patient match before
 * reading the chain or touching measurements. A second filing of the same report, or of its
 * correction, waits for the first and then reads what the first committed, so a late older version
 * finds it is no longer current and files nothing. The locks are database row locks, so a second
 * Tomcat node waits too.</p>
 *
 * <p><b>Repeatable.</b> The report's prior measurements are archived before the new ones are
 * written. When the patient is known, filing also archives that patient's measurements from
 * superseded versions of the same chain.</p>
 *
 * <p><b>After the upload commits.</b> Every upload entry runs its handlers inside a
 * {@code READ_COMMITTED} transaction whose report rows are not yet visible to anyone else, and a
 * locking read inside it would wait on a concurrent upload's own uncommitted row: a deadlock that
 * rolls back the whole upload. {@link #fileAfterCommit} therefore files in a NEW transaction
 * ({@code REQUIRES_NEW}, REPEATABLE READ) once the upload has committed. A failure there cannot
 * undo the upload. The upload commits a pending filing with its checksum, and filing retires that
 * entry in the same transaction as its measurement writes. The service replays pending entries
 * after a restart or a failed filing, and logs and audits failures.</p>
 *
 * <p>{@link #executeWithFiling} starts filing after the upload or match transaction has released its database
 * connection. Filing stays on the uploading thread and uses its own connection.</p>
 */
@Service
public class LabMeasurementFilingService {

    private static final Logger logger = MiscUtils.getLogger();

    /** Whole-transaction attempts on a lock failure (a deadlock or a lock wait timeout). */
    static final int MAX_ATTEMPTS = 3;

    /** The wait before the second attempt; doubled for the third. */
    static final long BACKOFF_MILLIS = 50;
    private static final int RECOVERY_BATCH_SIZE = 64;
    private static final java.time.Duration RECOVERY_RETRY_DELAY = java.time.Duration.ofMinutes(15);

    /** How a filing transaction ended. */
    enum Result {
        /** The report's measurements are filed. */
        FILED,
        /** A newer version of the report exists: nothing was archived or filed. */
        NOT_CURRENT,
        /**
         * ExcellerisON only: another version is current and none of its readings were on the chart,
         * so that version's measurements were filed in place of this report's.
         */
        FILED_CURRENT_VERSION,
        /** The report no longer has the expected patient match: nothing was archived or filed. */
        PATIENT_CHANGED,
        /** The report is gone (its upload was cleaned up before this ran): nothing was written. */
        LAB_REMOVED,
        /** This pending filing has already been processed or its patient match has changed. */
        HELD,
        NO_PENDING_FILING
    }

    private final PlatformTransactionManager transactions;
    private final Hl7TextInfoChainLockDao locks;
    private final ProviderLabRoutingDao routingLocks;
    private final PatientLabRoutingDao patientRoutings;
    private final MeasurementDao measurementDao;
    private final MeasurementsExtDao measurementsExtDao;
    private final MeasurementsDeletedDao measurementsDeletedDao;
    private final LabMeasurementFilingQueueDao filingQueue;
    private final BiFunction<String, IntPredicate, String> matchingLabs;
    private final BiFunction<String, String, LabMeasurementFilingDto> filingReader;
    private int recoveryCursor;
    private int recoverySweepEnd;

    private static final class CommittedFiling implements TransactionSynchronization {
        final List<Runnable> callbacks = new ArrayList<>();
        boolean committed;

        @Override
        public void afterCompletion(int status) {
            committed = status == STATUS_COMMITTED;
        }
    }

    /** Runs an owned upload or match transaction, then files its reports after transaction cleanup. */
    public static <T> T executeWithFiling(TransactionTemplate transaction, TransactionCallback<T> work) {
        var filing = new CommittedFiling();
        T result = transaction.execute(status -> {
            if (!status.isNewTransaction()) {
                throw new IllegalStateException("Lab filing dispatch requires an owned transaction");
            }
            TransactionSynchronizationManager.registerSynchronization(filing);
            return work.doInTransaction(status);
        });
        if (filing.committed) filing.callbacks.forEach(Runnable::run);
        return result;
    }

    // Two constructors: Spring is told which one builds the bean (without this it finds no default
    // constructor and the application does not start).
    @Autowired
    public LabMeasurementFilingService(
            PlatformTransactionManager transactions,
            Hl7TextInfoChainLockDao locks,
            ProviderLabRoutingDao routingLocks,
            PatientLabRoutingDao patientRoutings,
            MeasurementDao measurementDao,
            MeasurementsExtDao measurementsExtDao,
            MeasurementsDeletedDao measurementsDeletedDao,
            LabMeasurementFilingQueueDao filingQueue) {
        this(transactions, locks, routingLocks, patientRoutings, measurementDao, measurementsExtDao, measurementsDeletedDao,
                filingQueue, Hl7textResultsData::getMatchingLabs);
    }

    /** For tests: resolve a report's chain using the supplied filter before ordering its versions. */
    LabMeasurementFilingService(
            PlatformTransactionManager transactions,
            Hl7TextInfoChainLockDao locks,
            ProviderLabRoutingDao routingLocks,
            PatientLabRoutingDao patientRoutings,
            MeasurementDao measurementDao,
            MeasurementsExtDao measurementsExtDao,
            MeasurementsDeletedDao measurementsDeletedDao,
            LabMeasurementFilingQueueDao filingQueue,
            BiFunction<String, IntPredicate, String> matchingLabs) {
        this(transactions, locks, routingLocks, patientRoutings, measurementDao, measurementsExtDao, measurementsDeletedDao,
                filingQueue, matchingLabs, Hl7textResultsData::readMeasurementFiling);
    }

    /** For tests: also replace how an ExcellerisON chain's current version is read for filing. */
    LabMeasurementFilingService(
            PlatformTransactionManager transactions,
            Hl7TextInfoChainLockDao locks,
            ProviderLabRoutingDao routingLocks,
            PatientLabRoutingDao patientRoutings,
            MeasurementDao measurementDao,
            MeasurementsExtDao measurementsExtDao,
            MeasurementsDeletedDao measurementsDeletedDao,
            LabMeasurementFilingQueueDao filingQueue,
            BiFunction<String, IntPredicate, String> matchingLabs,
            BiFunction<String, String, LabMeasurementFilingDto> filingReader) {
        this.transactions = transactions;
        this.locks = locks;
        this.routingLocks = routingLocks;
        this.patientRoutings = patientRoutings;
        this.measurementDao = measurementDao;
        this.measurementsExtDao = measurementsExtDao;
        this.measurementsDeletedDao = measurementsDeletedDao;
        this.filingQueue = filingQueue;
        this.matchingLabs = matchingLabs;
        this.filingReader = filingReader;
    }

    /**
     * Files the report now. Joins the caller's transaction when there is one (the caller owns its
     * retry and its failure); otherwise runs its own, retrying the whole transaction on a lock
     * failure. Any other failure is thrown, and nothing of the filing is kept.
     *
     * @param dto the report and its results
     * @return how the filing ended
     */
    Result file(LabMeasurementFilingDto dto) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            return fileInTransaction(dto, false);
        }
        return attempts(dto, TransactionDefinition.PROPAGATION_REQUIRED, false);
    }

    /**
     * Files the report once the caller's transaction has committed, in a transaction of its own; or
     * at once when the caller has none. After the commit a failure is never thrown (it would make a
     * committed upload look failed): it is retried, logged and audited. At once, a failure is thrown.
     *
     * @param dto the report and its results
     */
    public void fileAfterCommit(LabMeasurementFilingDto dto) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()
                || !TransactionSynchronizationManager.isActualTransactionActive()) {
            file(dto);
            return;
        }
        int lab = Integer.parseInt(dto.labNo());
        filingQueue.enqueue(lab, dto.patient());
        LabMeasurementFilingDto submitted = dto.temporalAttempt() == null ? dto
                : dto.withAttempt(filingQueue.rehearsal(dao -> dao.enqueue(lab, dto.routedPatient())));
        for (var synchronization : TransactionSynchronizationManager.getSynchronizations()) {
            if (synchronization instanceof CommittedFiling filing) {
                filing.callbacks.add(() -> filedAfterCommit(submitted));
                return;
            }
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                filedAfterCommit(submitted);
            }
        });
    }

    /** What runs after the commit: never throws, except for a {@link VirtualMachineError}. */
    void filedAfterCommit(LabMeasurementFilingDto dto) {
        try {
            Result result = attempts(dto, TransactionDefinition.PROPAGATION_REQUIRES_NEW, true);
            if (result == Result.LAB_REMOVED) {
                logger.info("Lab {} was removed before its measurements were filed; nothing was filed",
                        () -> LogSafe.sanitize(dto.labNo()));
            }
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError error) {
                throw error;
            }
            deferFailedFiling(dto.labNo(), dto.patient(), dto.temporalAttempt(), failure);
        }
    }

    /** Called by the application's scheduler. A persistently failing report cannot block later ones. */
    public synchronized void recoverPendingFilings() {
        var pending = filingQueue.pendingAfter(recoveryCursor, java.time.Instant.now(), RECOVERY_BATCH_SIZE);
        // A steady stream of new reports can keep every page full. Finish this sweep at a fixed
        // report number so a lower-numbered filing that becomes due gets another turn.
        if (recoveryCursor == 0 && pending.size() == RECOVERY_BATCH_SIZE) {
            recoverySweepEnd = filingQueue.highestQueuedLabNo();
        }
        for (var filing : pending) {
            if (Thread.currentThread().isInterrupted()) return;
            String lab = filing.getId().toString();
            Long revision = null;
            try {
                String patient = java.util.Objects.toString(filing.getPatient(), "0");
                if (TemporalRehearsal.enabled()) {
                    var tx = new TransactionTemplate(transactions);
                    tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                    revision = tx.execute(status -> filingQueue.rehearsal(dao -> dao.tracked(filing.getId())
                            ? dao.pending(filing.getId(), Integer.parseInt(patient)) : null));
                    if (revision != null && revision == 0) {
                        throw new IllegalStateException("Missing current EPSILON filing revision");
                    }
                }
                var dto = Hl7textResultsData.readMeasurementFiling(lab, patient);
                if ((dto.temporalAttempt() == null) != (revision == null)) {
                    throw new IllegalStateException("Filing source changed");
                }
                filedAfterCommit(revision == null ? dto : dto.withAttempt(revision));
            } catch (RuntimeException unreadable) {
                deferFailedFiling(lab, filing.getPatient(), revision, unreadable);
            }
            recoveryCursor = filing.getId();
        }
        if (pending.size() < RECOVERY_BATCH_SIZE || recoveryCursor >= recoverySweepEnd) recoveryCursor = 0;
    }

    private void deferFailedFiling(String lab, Integer patient, Long revision, Throwable failure) {
        var transaction = new TransactionTemplate(transactions);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        RuntimeException deferralFailure = null;
        try {
            boolean firstFailure = Boolean.TRUE.equals(transaction.execute(status -> {
                int report = Integer.parseInt(lab);
                if (TemporalRehearsal.enabled() && filingQueue.rehearsal(dao -> {
                    if (!dao.tracked(report)) return revision != null;
                    if (revision == null || revision == 0) {
                        throw new IllegalStateException("Cannot defer unversioned EPSILON work");
                    }
                    return dao.pending(report, patient == null ? 0 : patient) != revision;
                })) return false;
                if (filingQueue.discardIfReportInfoMissing(report, patient)) {
                    if (revision != null) finish(revision, Result.LAB_REMOVED);
                    return false;
                }
                var now = java.time.Instant.now();
                return filingQueue.deferAfterFailure(report, patient, now, now.plus(RECOVERY_RETRY_DELAY));
            }));
            if (!firstFailure) return;
        } catch (RuntimeException failedUpdate) {
            deferralFailure = failedUpdate;
        }
        reportFailure(lab, patient, failure, deferralFailure);
    }

    private void reportFailure(String lab, Integer patient, Throwable failure, RuntimeException deferralFailure) {
        // Neither the message nor the cause's message: a database error can quote the values it was
        // writing, which are a patient's results.
        try {
            Throwable root = failure;
            Set<Throwable> seen = new HashSet<>();
            seen.add(root);
            while (root.getCause() != null && seen.add(root.getCause())) {
                root = root.getCause();
            }
            String failureClass = failure.getClass().getName();
            String rootClass = root.getClass().getName();
            logger.error("Lab {} was committed but its measurements were not filed ({}, caused by {}); "
                            + "automatic retry is pending. You can also re-match the lab to file them",
                    () -> LogSafe.sanitize(lab), () -> failureClass, () -> rootClass);
            if (deferralFailure != null) {
                logger.error("Could not update the pending measurement filing for lab {} {}",
                        () -> LogSafe.sanitize(lab), () -> LogSafe.exceptionTrace(deferralFailure));
            }
        } catch (Throwable _) {
            // The failure path must not itself throw into the committing caller.
        }
        try {
            LogAction.addLog(Provider.SYSTEM_PROVIDER_NO, LogConst.UPDATE, LogConst.CON_HL7_LAB, lab,
                    null, patient == null ? null : String.valueOf(patient),
                    "lab measurement filing failed");
        } catch (Throwable _) {
            // The audit row is best effort here; the ERROR line above is the record that remains.
        }
    }

    /** One transaction per attempt; a lock failure is retried with a short backoff. */
    private Result attempts(LabMeasurementFilingDto dto, int propagation, boolean pending) {
        TransactionTemplate template = new TransactionTemplate(transactions);
        template.setPropagationBehavior(propagation);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        long backoff = BACKOFF_MILLIS;
        for (int attempt = 1; ; attempt++) {
            try {
                return template.execute(status -> fileInTransaction(dto, pending));
            } catch (RuntimeException lockFailure) {
                if (!isLockFailure(lockFailure) || attempt >= MAX_ATTEMPTS) {
                    throw lockFailure;
                }
                try {
                    Thread.sleep(backoff);
                } catch (InterruptedException _) {
                    // Someone wants this thread to stop: keep the flag and give the failure up.
                    Thread.currentThread().interrupt();
                    throw lockFailure;
                }
                backoff *= 2;
            }
        }
    }

    /**
     * Whether a failure is the database refusing a lock: a deadlock victim or a lock wait timeout, which a
     * second attempt of the whole transaction can get past. Nothing in this application translates JPA
     * exceptions to Spring's ({@link PessimisticLockingFailureException}), so a real deadlock arrives as
     * Jakarta's or Hibernate's own exception, or as the driver's {@link SQLException}: the whole cause
     * chain is read, for any of them.
     */
    public static boolean isLockFailure(Throwable failure) {
        Set<Throwable> seen = new HashSet<>();
        for (Throwable cause = failure; cause != null && seen.add(cause); cause = cause.getCause()) {
            // org.hibernate.PessimisticLockException is the superclass of both
            // org.hibernate.exception.LockAcquisitionException and LockTimeoutException.
            if (cause instanceof PessimisticLockingFailureException
                    || cause instanceof jakarta.persistence.PessimisticLockException
                    || cause instanceof jakarta.persistence.LockTimeoutException
                    || cause instanceof org.hibernate.PessimisticLockException) {
                return true;
            }
            // 40001: serialization failure / deadlock; MariaDB 1213 deadlock, 1205 lock wait timeout.
            if (cause instanceof SQLException sql
                    && ("40001".equals(sql.getSQLState()) || sql.getErrorCode() == 1213 || sql.getErrorCode() == 1205)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The filing itself, in the caller's transaction. Locks first, then reads, then writes.
     */
    private Result fileInTransaction(LabMeasurementFilingDto dto, boolean pending) {
        String labNo = dto.labNo().trim();
        int report = Integer.parseInt(labNo);
        // Locks BEFORE any plain read: under REPEATABLE READ a locking read does not open the
        // consistent-read snapshot, so the reads that follow see what the thread that held these
        // rows committed. Always the same order: accession, filler order number, the report's own row.
        Map<Integer, Hl7TextInfo> lockedReports = lockReports(report, dto.accession(), dto.fillerOrderNumber());
        Hl7TextInfo own = lockedReports.get(report);
        Long revision = dto.temporalAttempt();
        if (TemporalRehearsal.enabled() && filingQueue.rehearsal(dao -> dao.tracked(report)) != (revision != null)) {
            throw new IllegalStateException("Missing or changed EPSILON filing source");
        }
        if (revision != null) {
            if (pending) {
                long currentRevision = filingQueue.rehearsal(dao -> dao.pending(report, dto.routedPatient()));
                if (currentRevision == 0 || currentRevision != revision) return Result.NO_PENDING_FILING;
            } else {
                revision = filingQueue.rehearsal(dao -> dao.immediate(report, dto.routedPatient()));
            }
        }
        if (own == null && revision == null) {
            if (pending) filingQueue.complete(report, dto.patient());
            return Result.LAB_REMOVED;
        }
        if (pending && !filingQueue.complete(report, dto.patient())) {
            return Result.NO_PENDING_FILING;
        }
        if (own == null) return finish(revision, Result.LAB_REMOVED);
        var reportRoutings = patientRoutings.findByLabNoAndLabTypeForUpdate(report, PatientLabRoutingDao.HL7);
        if (!matchesPatient(reportRoutings, dto.patient())) {
            return finish(revision, Result.PATIENT_CHANGED);
        }

        // Reused accessions can span patients. Select this chart's reports before ranking revisions.
        String[] patientChain = matchingLabs.apply(labNo, version -> {
            if (!lockedReports.containsKey(version)) {
                throw new IllegalStateException("The resolved lab chain extends beyond the locked reports");
            }
            return version == report || belongsToPatientChart(version, dto.patient());
        }).split(",");
        if (!Arrays.asList(patientChain).contains(labNo)) {
            throw new IllegalStateException("The incoming lab is absent from its resolved version chain");
        }
        if (revision != null) {
            // Check the rehearsal boundary before comparing messages from a reused accession.
            if (!filingQueue.rehearsal(dao -> {
                if (!dao.capturedFor(report, dto.routedPatient())) return false;
                for (String version : patientChain) {
                    int prior = reportNumber(version);
                    if (prior != report && !dao.tracked(prior)) return false;
                }
                return true;
            })) return finish(revision, Result.HELD);
            // A different upload can contain the same patient fragment. Rank each distinct
            // report by its first delivery, even if the resend's callback runs first.
            if (!labNo.equals(Hl7textResultsData.currentVersion(patientChain, false, true))) {
                return finish(revision, Result.NOT_CURRENT);
            }
            return fileEpsilon(dto, report, revision, new LinkedHashSet<>(Arrays.asList(patientChain)));
        }
        String current = Hl7textResultsData.currentVersion(patientChain, dto.revisionOrdered(), dto.ontario() || dto.gdml()).trim();
        if (TemporalRehearsal.enabled() && filingQueue.rehearsal(dao -> {
            for (String version : patientChain) {
                if (dao.tracked(reportNumber(version))) return true;
            }
            return false;
        })) throw new IllegalStateException("Mixed EPSILON and legacy version chain");
        if (!labNo.equals(current)) {
            // An older-numbered GDML upload may commit after the newest one filed its partial
            // history. Its pending obligation completes the current report with that earlier part.
            boolean pendingGdml = pending && dto.gdml();
            if (dto.patient() == null || !pendingGdml && (!dto.ontario() || hasReadings(current, dto.patient()))) {
                return Result.NOT_CURRENT;
            }
            // Dynacare and ExcellerisON keep the first delivery of each distinct report, so which version is
            // current depends on the deliveries visible when the filing runs, not only on the
            // highest lab number. Overlapping uploads can each see an incomplete chain and each
            // decide that another version is current: the correction's own filing saw a
            // re-enveloped copy (a higher number) before the earlier original committed, and the
            // copy's filing later saw the full chain. Neither filed the correction, and both
            // filing obligations were spent. The filing that sees the current version without its
            // readings on this chart therefore files it, under the same chain locks.
            LabMeasurementFilingDto currentFiling = rebuildLockedFiling(current, dto.patient(), lockedReports.get(reportNumber(current)));
            archive(current, dto.patient(), new LinkedHashSet<>(Arrays.asList(patientChain)));
            store(currentFiling.measurements());
            // Its own pending filing, if still queued, now has nothing left to do.
            filingQueue.complete(reportNumber(current), dto.patient());
            return Result.FILED_CURRENT_VERSION;
        }

        // A GDML projection can contain prior messages. Recheck its source and routed chart under
        // the same locks that protect the archive, since a prior message may have been rematched.
        var currentFiling = dto.gdml() && dto.patient() != null ? rebuildLockedFiling(labNo, dto.patient(), own) : dto;
        archive(labNo, dto.patient(), new LinkedHashSet<>(Arrays.asList(patientChain)));
        store(currentFiling.measurements());
        return Result.FILED;
    }

    private Result finish(Long revision, Result result) {
        if (revision != null) {
            filingQueue.rehearsal(dao -> {
                dao.finish(revision, result.name());
                return null;
            });
            if (result == Result.HELD) {
                logger.warn("EPSILON rehearsal held a complete measurement set for review");
            }
        }
        return result;
    }

    private Result fileEpsilon(LabMeasurementFilingDto dto, int report, long revision, Set<String> versions) {
        var evidence = filingQueue.rehearsal(dao -> dao.verify(dao.source(report)));
        var projected = EpsilonFilingProjection.project(dto, evidence, TemporalRehearsal.configured().clinic().zone());
        if (projected.isEmpty()) return finish(revision, Result.HELD);
        for (String version : versions) {
            int prior = reportNumber(version);
            if (prior != report && !filingQueue.rehearsal(dao -> {
                var source = dao.source(prior);
                return source.patient() == dto.routedPatient()
                        && "CANDIDATE".equals(dao.verify(source).disposition());
            })) return finish(revision, Result.HELD);
            for (Measurement old : measurementDao.findByValue("lab_no", version)) {
                if (!dto.patient().equals(old.getDemographicId())
                        || !filingQueue.rehearsal(dao -> dao.linked(old.getId(), prior, dto.patient()))) {
                    return finish(revision, Result.HELD);
                }
            }
        }
        archive(dto.labNo(), dto.patient(), versions, true);
        var ids = store(projected);
        filingQueue.rehearsal(dao -> {
            for (int i = 0; i < ids.size(); i++) {
                var clock = evidence.group().results().get(i).clock();
                dao.link(revision, report, dto.patient(), ids.get(i), clock.order(), clock.observation(), 1);
            }
            return null;
        });
        return finish(revision, Result.FILED);
    }

    private Map<Integer, Hl7TextInfo> lockReports(int report, String accession, String fillerOrderNumber) {
        var reports = new java.util.TreeMap<Integer, Hl7TextInfo>();
        locks.lockByAccession(accession).forEach(row -> reports.put(row.getLabNumber(), row));
        locks.lockByFillerOrderNumber(fillerOrderNumber).forEach(row -> reports.put(row.getLabNumber(), row));
        Hl7TextInfo own = locks.lockByLabNumber(report);
        if (own == null) return Map.of();
        reports.put(report, own);
        reports.keySet().forEach(routingLocks::lockRoutingReport);
        return reports;
    }

    /** Acquire the filing locks before changing ownership of a Dynacare report. */
    public Map<Integer, Hl7TextInfo> lockDynacareMove(Hl7TextInfo source) {
        if (source == null || !TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Dynacare chart changes require a stored report and a transaction");
        }
        var reports = lockReports(source.getLabNumber(), source.getAccessionNumber(), source.getFillerOrderNum());
        if (!reports.containsKey(source.getLabNumber())) throw new IllegalStateException("Dynacare report is no longer available");
        return reports;
    }

    /**
     * Rebuild the affected charts from the routes visible after a match or unlink.
     * Return the archived measurements so an unlink can audit every superseded row.
     */
    public List<Measurement> rebuildDynacareMove(Map<Integer, Hl7TextInfo> lockedReports, int selected,
                                                 List<Integer> formerVersions, Set<Integer> priorPatients, int destination) {
        if (!TransactionSynchronizationManager.isActualTransactionActive() || !lockedReports.keySet().containsAll(formerVersions)) {
            throw new IllegalStateException("Dynacare chart changes require the full locked history");
        }
        var affected = new java.util.TreeSet<>(priorPatients);
        if (destination == PatientLabRoutingDao.UNMATCHED) {
            // The inbox entry for the detached part must no longer inherit another part's flag.
            var handler = Factory.getHandler(Integer.toString(selected));
            if (!(handler instanceof GDMLHandler)) throw new IllegalStateException("Cannot read the unlinked Dynacare report");
            lockedReports.get(selected).setResultStatus(MessageHandler.hasCurrentAbnormalResult(handler) ? "A" : null);
        } else {
            affected.add(destination);
        }
        var archived = new ArrayList<Measurement>();
        for (int patient : affected) {
            Integer anchor = patient == destination ? Integer.valueOf(selected) : formerVersions.stream()
                    .filter(version -> liveRouteMatches(version, patient)).findFirst().orElse(null);
            var replaced = new LinkedHashSet<String>();
            formerVersions.forEach(version -> replaced.add(version.toString()));
            if (anchor == null) {
                archived.addAll(archive(Integer.toString(selected), patient, replaced));
                continue;
            }
            String[] chain = matchingLabs.apply(anchor.toString(), version -> {
                if (!lockedReports.containsKey(version)) {
                    throw new IllegalStateException("Dynacare history changed beyond the locked reports");
                }
                return liveRouteMatches(version, patient);
            }).split(",");
            String current = Hl7textResultsData.currentVersion(chain, false, true).trim();
            replaced.addAll(Arrays.asList(chain));
            LabMeasurementFilingDto projection = rebuildLockedFiling(current, patient, lockedReports.get(reportNumber(current)));
            for (String version : chain) {
                if (!current.equals(version)) rebuildLockedFiling(version, patient, lockedReports.get(reportNumber(version)));
            }
            archived.addAll(archive(current, patient, replaced));
            store(projection.measurements());
            filingQueue.complete(reportNumber(current), patient);
        }
        return archived;
    }

    private boolean liveRouteMatches(int report, int patient) {
        return matchesPatient(patientRoutings.findByLabNoAndLabTypeForUpdate(report, PatientLabRoutingDao.HL7), patient);
    }

    private LabMeasurementFilingDto rebuildLockedFiling(String lab, Integer patient, Hl7TextInfo metadata) {
        var current = filingReader.apply(lab, patient.toString());
        if (current == null || !lab.equals(current.labNo().trim()) || !patient.equals(current.patient())) {
            throw new IllegalStateException("The current lab version could not be read for filing");
        }
        // A newly matched earlier part can change the current report's inbox flag in either direction.
        if (current.gdml()) metadata.setResultStatus(current.gdmlAbnormal() ? "A" : null);
        return current;
    }

    /** The numeric id of a lab number from a version chain; a non-numeric one is a data fault. */
    private static int reportNumber(String labNo) {
        try {
            return Integer.parseInt(labNo);
        } catch (NumberFormatException malformed) {
            throw new IllegalStateException("Malformed lab number in version history", malformed);
        }
    }

    /** Whether any active reading of this patient's chart came from the report. */
    private boolean hasReadings(String report, Integer patient) {
        return measurementDao.findByValue("lab_no", report).stream()
                .anyMatch(measurement -> patient.equals(measurement.getDemographicId()));
    }

    private boolean belongsToPatientChart(int report, Integer patient) {
        var routings = patientRoutings.findByLabNoAndLabTypeForUpdate(report, PatientLabRoutingDao.HL7);
        if (matchesPatient(routings, patient)) return true;
        // A legacy unlink could clear the route while leaving the report's readings on the chart.
        if (patient == null || !matchesPatient(routings, null)) return false;
        return measurementDao.findByValue("lab_no", Integer.toString(report)).stream()
                .anyMatch(measurement -> patient.equals(measurement.getDemographicId()));
    }

    private static boolean matchesPatient(List<PatientLabRouting> routings, Integer patient) {
        if (patient == null) {
            return routings.stream().noneMatch(row -> row.getDemographicNo() != null && row.getDemographicNo() > 0);
        }
        return !routings.isEmpty() && routings.stream().allMatch(row -> patient.equals(row.getDemographicNo()));
    }

    /**
     * Archives, then removes, the measurements of every version of the chain, the report's own
     * included, so the chart holds exactly one version's values and a repeat does not double them.
     * Only this patient's values: the chain is resolved by accession number alone, so a recycled
     * accession can put another patient's report in it.
     */
    private List<Measurement> archive(String labNo, Integer patient, Set<String> versions) {
        return archive(labNo, patient, versions, false);
    }

    private List<Measurement> archive(String labNo, Integer patient, Set<String> versions, boolean linked) {
        List<MeasurementsDeleted> deleted = new ArrayList<>();
        List<Measurement> removed = new ArrayList<>();
        for (String version : versions) {
            boolean own = version.equals(labNo);
            for (Measurement m : measurementDao.findByValue("lab_no", version)) {
                Integer owner = m.getDemographicId();
                // With no patient to compare against, replace only this report's own rows.
                // Otherwise never touch another patient's rows, nor unowned rows of another version.
                boolean replace = patient == null ? own : (owner != null ? patient.equals(owner) : own);
                if (replace) {
                    deleted.add(new MeasurementsDeleted(m));
                    removed.add(m);
                }
            }
        }
        measurementsDeletedDao.batchPersistAtomically(deleted);
        if (linked) filingQueue.rehearsal(dao -> {
            for (var row : deleted) dao.archive(row.getOriginalId(), row.getDemographicNo(), row.getId());
            return null;
        });
        measurementDao.batchRemoveAtomically(removed);
        return removed;
    }

    private List<Integer> store(List<FiledMeasurementDto> results) {
        List<Integer> ids = new ArrayList<>(results.size());
        List<MeasurementsExt> extensions = new ArrayList<>();
        for (FiledMeasurementDto result : results) {
            // Fresh transient entity per attempt: a rolled-back attempt's persist() may have already
            // assigned a database id in memory, which would fail a retry as a detached entity.
            Measurement measurement = result.newTransientMeasurement();
            measurementDao.persist(measurement);
            int measurementId = measurement.getId();
            ids.add(measurementId);
            for (Map.Entry<String, String> extension : result.extensions().entrySet()) {
                MeasurementsExt me = new MeasurementsExt();
                me.setMeasurementId(measurementId);
                me.setKeyVal(extension.getKey());
                me.setVal(extension.getValue());
                extensions.add(me);
            }
        }
        // Every extension in one list, the "blocked" one included: a failure rolls back them all.
        measurementsExtDao.batchPersistAtomically(extensions, 50);
        return ids;
    }
}
