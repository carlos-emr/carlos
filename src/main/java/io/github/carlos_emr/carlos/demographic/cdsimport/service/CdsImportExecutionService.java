/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsImportException;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsImportStatementWaits;

import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImportJobDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImportPatientDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImportReceiptDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImportUnitDto;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.function.LongSupplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** HTTP-independent supervised execution; no transaction spans source work, preparation or reports. */
@Service
public class CdsImportExecutionService {
    private static final org.apache.logging.log4j.Logger LOG =
            org.apache.logging.log4j.LogManager.getLogger(CdsImportExecutionService.class);
    private static final Set<String> COMPLETE =
            Set.of("COMPLETE", "COMPLETE_WITH_NONLOSSY_WARNINGS", "ALREADY_COMPLETE");
    private final CdsImportLedgerService ledger;
    private final CdsImportUnitService units;
    private final CdsImportJobService jobs;
    private final CdsImportPlanningService planning;
    private final CdsImportNativeService nativeRecords;
    private final CdsImportAccessService access;
    private final CdsImportConfigurationService configuration;
    private final CdsImportMaintenanceService maintenance;
    private final CdsImportResultService results;
    private final CdsImportCoordinatorService coordinators;
    private final CdsImportFileVerificationService fileVerification;
    private final CdsImportTargetSafetyService safety;
    private final CdsImportFailureEvidenceService failureEvidence;
    private final CdsFieldParser fields;
    private final LongSupplier nanoTime;
    private final java.util.concurrent.atomic.AtomicReference<ResumeAttempt> fatalResume =
            new java.util.concurrent.atomic.AtomicReference<>();

    @Autowired
    public CdsImportExecutionService(
            CdsImportLedgerService ledger,
            CdsImportUnitService units,
            CdsImportJobService jobs,
            CdsImportPlanningService planning,
            CdsImportNativeService nativeRecords,
            CdsImportAccessService access,
            CdsImportConfigurationService configuration,
            CdsImportMaintenanceService maintenance,
            CdsImportResultService results,
            CdsImportCoordinatorService coordinators,
            CdsImportFileVerificationService fileVerification,
            CdsImportTargetSafetyService safety,
            CdsImportFailureEvidenceService failureEvidence,
            CdsFieldParser fields) {
        this(
                ledger,
                units,
                jobs,
                planning,
                nativeRecords,
                access,
                configuration,
                maintenance,
                results,
                coordinators,
                fileVerification,
                safety,
                failureEvidence,
                fields,
                System::nanoTime);
    }

    CdsImportExecutionService(
            CdsImportLedgerService ledger,
            CdsImportUnitService units,
            CdsImportJobService jobs,
            CdsImportPlanningService planning,
            CdsImportNativeService nativeRecords,
            CdsImportAccessService access,
            CdsImportConfigurationService configuration,
            CdsImportMaintenanceService maintenance,
            CdsImportResultService results,
            CdsImportCoordinatorService coordinators,
            CdsImportFileVerificationService fileVerification,
            CdsImportTargetSafetyService safety,
            CdsImportFailureEvidenceService failureEvidence,
            CdsFieldParser fields,
            LongSupplier nanoTime) {
        this.ledger = ledger;
        this.units = units;
        this.jobs = jobs;
        this.planning = planning;
        this.nativeRecords = nativeRecords;
        this.access = access;
        this.configuration = configuration;
        this.maintenance = maintenance;
        this.results = results;
        this.coordinators = coordinators;
        this.fileVerification = fileVerification;
        this.safety = safety;
        this.failureEvidence = failureEvidence;
        this.fields = fields;
        this.nanoTime = nanoTime;
    }

    /** Clinical continuation is determined by the durable, audited resume event. */
    public CdsImportJobDto execute(String runId) {
        return executeCoordinated(runId, false);
    }

    /** A pending review may deliver stopped reports without consuming any clinical recovery intent. */
    public CdsImportJobDto reportOnly(String runId) {
        return executeCoordinated(runId, true);
    }

    /**
     * Carries out the release that a cancel asked for, in a one-shot process that has no
     * dispatcher. Nothing else of the run is touched, so the operator who started it need not
     * still be authorized. A worker that has the coordinator carries the same request out.
     */
    public void releaseCancelled(String runId) {
        try (var coordinator = coordinators.acquire()) {
            releaseCancelled(runId, coordinator);
        } catch (CdsImportException busy) {
            if (!"IMPORT_COORDINATOR_BUSY".equals(busy.getCode())) throw busy;
        }
    }

    /**
     * A failed attempt has closed its own maintenance owner by now, and CARLOS stays closed. Only
     * an explicit cancel of a run that wrote nothing opens it again, also when the cancel arrived
     * while a worker ran the import or delivered its reports.
     */
    private boolean releaseCancelled(
            String runId, CdsImportCoordinatorService.Owner coordinator) {
        if (!ledger.cancelledReleaseRequested(runId)) return false;
        deliver(runId, releaseMaintenance(runId), coordinator);
        return true;
    }

    private CdsImportJobDto executeCoordinated(String runId, boolean reportOnly) {
        try (var coordinator = coordinators.acquire()) {
            CdsImportJobDto job = executeOwned(runId, reportOnly, coordinator);
            return releaseCancelled(runId, coordinator) ? ledger.status(runId) : job;
        } catch (CdsImportException busy) {
            if (Set.of("IMPORT_COORDINATOR_BUSY", "IMPORT_BUSY", "MAINTENANCE_OWNER_BUSY")
                    .contains(busy.getCode())) return ledger.status(runId);
            throw busy;
        }
    }

    /** Runs on a healthy supervisor thread after the failed worker has unwound its transaction/window. */
    public void superviseFatal(String runId) {
        try (var coordinator = coordinators.acquire()) {
            ResumeAttempt attempted = fatalResume.get();
            if (attempted != null && runId.equals(attempted.run()))
                ledger.refuseResumeIntent(runId, attempted.event(), "WORKER_FATAL");
            long epoch = ledger.status(runId).ownerEpoch();
            ledger.workerStopped(runId, epoch);
            deliver(runId, epoch);
            // The dead worker can no longer honour a cancel it was given. This queues the release for
            // the next worker; it must follow the delivery, which takes the run out of the queue.
            ledger.cancelledReleaseRequested(runId);
            if (attempted != null && runId.equals(attempted.run()))
                fatalResume.compareAndSet(attempted, null);
        }
    }

    private CdsImportJobDto executeOwned(
            String runId, boolean reportOnly, CdsImportCoordinatorService.Owner coordinator) {
        CdsImportJobDto job = ledger.status(runId);
        long resumeEvent = reportOnly ? 0 : ledger.pendingResumeEvent(runId);
        ResumeAttempt attempt = new ResumeAttempt(runId, resumeEvent);
        long epoch = job.ownerEpoch();
        String currentPatient = null;
        String currentUnit = null;
        CdsImportMaintenanceService.Owner completedOwner = null;
        // The attempt's stall window also bounds its statement waits; released before any
        // failure is recorded, so recording it never inherits a stalled window.
        CdsImportStatementWaits.Binding waits = null;
        try {
            var readContext = jobs.loadContext(runId);
            var document = readContext.document();
            access.context(document.actor(), document.command(), null);
            if (reportOnly
                    && !Set.of(
                                    "COMPLETE",
                                    "DRY_RUN_COMPLETE",
                                    "INCOMPLETE",
                                    "RECONCILIATION_REQUIRED",
                                    "FAILED_BEFORE_WRITE",
                                    "CANCELLED_BEFORE_WRITE",
                                    "DRY_RUN_INCOMPLETE",
                                    "REVIEW_REQUIRED",
                                    "ABANDONED")
                            .contains(job.state())) return ledger.status(runId);
            // The durable current control is authoritative; a stale queue boolean is never new
            // consent.
            boolean resume = !reportOnly && resumeEvent > 0;
            // An abandoned run, like a completed one, only retries its release proof and reports.
            if (Set.of("COMPLETE", "DRY_RUN_COMPLETE", "ABANDONED").contains(job.state())
                    || reportOnly
                    || !resume
                            && Set.of(
                                            "INCOMPLETE",
                                            "RECONCILIATION_REQUIRED",
                                            "FAILED_BEFORE_WRITE",
                                            "CANCELLED_BEFORE_WRITE",
                                            "DRY_RUN_INCOMPLETE",
                                            "REVIEW_REQUIRED")
                                    .contains(job.state())) {
                boolean releasePending = ledger.maintenanceReleasePending(runId);
                boolean retryRelease =
                        releasePending
                                && (resume || ledger.maintenanceReleaseRetryRequested(runId));
                if (retryRelease) epoch = releaseMaintenance(runId);
                boolean deliverReports = retryRelease;
                if (!deliverReports) {
                    var reportState = ledger.summary(runId);
                    deliverReports =
                            !Boolean.TRUE.equals(reportState.get("reportsDelivered"))
                                    || !Boolean.TRUE.equals(reportState.get("cleanupComplete"));
                }
                if (deliverReports) {
                    epoch = ledger.claimReporting(runId);
                    deliver(runId, epoch, coordinator);
                }
                return ledger.status(runId);
            }
            CdsImportStallWindow window = attemptWindow();
            Runnable attemptCheckpoint = window::checkpoint;
            waits = window.bindWaits(CdsImportStallWindow.WORKER_STALLED);
            attemptCheckpoint.run();
            coordinator.check();
            configuration.requireEnabled();
            if (!job.rulesetDigest()
                            .equals(
                                    CdsImportJobService.rulesetDigest(
                                            document.command(), configuration))
                    || !job.optionsDigest()
                            .equals(CdsImportJobService.optionsDigest(document.command())))
                throw new CdsImportException("IMPORT_RULESET_OR_OPTIONS_INCOMPATIBLE");
            // IMP-1: a unit never commits an unsealed field witness, so refuse before any claim.
            configuration.requireNativeBaselineKey();
            try (var owner = maintenance.acquire()) {
                safety.verify(owner);
                attemptCheckpoint.run();
                boolean preflightRecovery = resume || job.ownerEpoch() > 0;
                epoch = ledger.claimPreparation(runId, coordinator, owner, resume);
                if (!ledger.isSealed(runId)) {
                    epoch = ledger.claimPlanning(runId, coordinator, owner);
                    ledger.resolveReauthorizedAccess(runId, epoch);
                    if (preflightRecovery) ledger.preparePreflightResume(runId, epoch);
                    final long planningEpoch = epoch;
                    try (var control =
                            ioControl(
                                    runId,
                                    planningEpoch,
                                    coordinator,
                                    owner,
                                    attemptCheckpoint)) {
                        var snapshot = jobs.snapshot(runId, planningEpoch, document, control);
                        attemptCheckpoint.run();
                        ledger.inventoryDiscovered(
                                runId,
                                epoch,
                                snapshot.files(),
                                snapshot.patientXmlFiles(),
                                snapshot.totalBytes());
                        owner.readIo(
                                () -> {
                                    planning.plan(
                                            runId, planningEpoch, document, snapshot, control);
                                    return null;
                                });
                    }
                    attemptCheckpoint.run();
                    job = ledger.status(runId);
                    if ("REVIEW_REQUIRED".equals(job.state())) {
                        ledger.release(runId, epoch);
                        deliver(runId, epoch, coordinator);
                        return ledger.status(runId);
                    }
                }
                job = ledger.status(runId);
                if (document.command().dryRun()) {
                    attemptCheckpoint.run();
                    ledger.completeDryRun(runId, epoch);
                    if ("DRY_RUN_COMPLETE".equals(ledger.status(runId).state())
                            && ledger.heldPatients(runId) == 0) {
                        owner.allowReopen();
                        owner.close();
                        settleRelease(runId, epoch, owner);
                    }
                    deliver(runId, epoch, coordinator);
                    return ledger.status(runId);
                }
                boolean recovery =
                        resume
                                || Set.of("RUNNING", "FINALIZING", "RECONCILING")
                                        .contains(job.state());
                epoch = ledger.claimExecution(runId, coordinator, owner);
                try (var control =
                        ioControl(
                                runId,
                                epoch,
                                coordinator,
                                owner,
                                attemptCheckpoint)) {
                    fileVerification.verify(runId, epoch, control);
                }
                attemptCheckpoint.run();
                // Verify current-run receipts before new writes. Completed patients retain their
                // existing publication.
                String patientAfter = "";
                while (true) {
                    List<CdsImportPatientDto> patientPage =
                            ledger.patients(runId, patientAfter, 100);
                    if (patientPage.isEmpty()) break;
                    for (CdsImportPatientDto patient : patientPage) {
                        attemptCheckpoint.run();
                        if (!COMPLETE.contains(patient.state())) {
                            if (recovery)
                                ledger.preparePatientResume(runId, epoch, patient.patientKey());
                            String after = "";
                            while (true) {
                                List<CdsImportUnitDto> page =
                                        ledger.units(runId, patient.patientKey(), after, 100);
                                if (page.isEmpty()) break;
                                for (CdsImportUnitDto unit : page) {
                                    attemptCheckpoint.run();
                                    if (Set.of("COMMITTED", "ALREADY_COMPLETE")
                                            .contains(unit.state())) {
                                        currentPatient = unit.patientKey();
                                        currentUnit = unit.unitKey();
                                        executeUnit(
                                                runId,
                                                epoch,
                                                unit.unitKey(),
                                                () -> {
                                                    throw new CdsImportException(
                                                            "COMMITTED_UNIT_REPLAY_REFUSED");
                                                },
                                                attemptCheckpoint);
                                    }
                                    after = unit.unitKey();
                                }
                                if (page.size() < 100)
                                    break; // Execution uses an already sealed unit key set.
                            }
                        }
                        patientAfter = patient.patientKey();
                    }
                    if (patientPage.size() < 100) break;
                }
                while (true) {
                    attemptCheckpoint.run();
                    configuration.requireEnabled();
                    coordinator.check();
                    if (ledger.status(runId).cancelRequested())
                        throw new CdsImportException("IMPORT_CANCELLED");
                    List<CdsImportUnitDto> ready = ledger.readyUnits(runId, 100);
                    if (ready.isEmpty()) break;
                    for (CdsImportUnitDto unit : ready) {
                        attemptCheckpoint.run();
                        currentPatient = unit.patientKey();
                        currentUnit = unit.unitKey();
                        var work = planning.work(runId, unit, readContext);
                        owner.read(
                                () ->
                                        access.context(
                                                work.actor(),
                                                work.command(),
                                                ledger.patientStatus(runId, unit.patientKey())
                                                        .targetDemographicNo()));
                        final long preparationEpoch = epoch;
                        try (var control =
                                ioControl(
                                        runId,
                                        preparationEpoch,
                                        coordinator,
                                        owner,
                                        attemptCheckpoint)) {
                            planning.publishValues(
                                    runId, preparationEpoch, work, control, readContext);
                            owner.readIo(
                                    () -> {
                                        nativeRecords.prepare(
                                                runId,
                                                preparationEpoch,
                                                unit,
                                                work.record(),
                                                work.command(),
                                                work.snapshot(),
                                                work.xmlRelative());
                                        return null;
                                    });
                        }
                        attemptCheckpoint.run();
                        final long unitEpoch = epoch;
                        executeUnit(
                                runId,
                                epoch,
                                unit.unitKey(),
                                () ->
                                        nativeRecords.write(
                                                runId,
                                                unitEpoch,
                                                unit,
                                                work.record(),
                                                work.command(),
                                                work.actor(),
                                                work.snapshot(),
                                                work.xmlRelative()),
                                attemptCheckpoint);
                        attemptCheckpoint.run();
                    }
                }
                currentPatient = null;
                currentUnit = null;
                try (var control =
                        ioControl(
                                runId,
                                epoch,
                                coordinator,
                                owner,
                                attemptCheckpoint)) {
                    fileVerification.verify(runId, epoch, control);
                }
                attemptCheckpoint.run();
                if (recovery) ledger.resolveRecoveredExecution(runId, epoch);
                String after = "";
                while (true) {
                    List<CdsImportPatientDto> page = ledger.patients(runId, after, 100);
                    if (page.isEmpty()) break;
                    for (CdsImportPatientDto patient : page) {
                        currentPatient = patient.patientKey();
                        currentUnit = null;
                        if (!CdsImportLedgerService.FINAL_PATIENT.contains(patient.state())) {
                            attemptCheckpoint.run();
                            final long finalEpoch = epoch;
                            owner.read(
                                    () -> {
                                        ledger.finalizePatient(
                                                runId,
                                                finalEpoch,
                                                patient.patientKey(),
                                                nativeRecords::verify);
                                        return null;
                                    });
                        }
                        after = patient.patientKey();
                    }
                    if (page.size() < 100) break;
                }
                ledger.finish(runId, epoch);
                if ("COMPLETE".equals(ledger.status(runId).state())
                        && ledger.heldPatients(runId) == 0) {
                    completedOwner = owner;
                    owner.allowReopen();
                }
            }
            if (completedOwner != null) settleRelease(runId, epoch, completedOwner);
        } catch (Exception failure) {
            if (waits != null) waits.close();
            if (failure instanceof CdsImportException fenced
                    && Set.of(
                                    "OWNER_FENCED",
                                    "IMPORT_COORDINATOR_LOST",
                                    "MAINTENANCE_OWNER_BUSY",
                                    "IMPORT_BUSY",
                                    "IMPORT_COORDINATOR_BUSY",
                                    "IMPORT_REVIEW_PENDING",
                                    "REVIEW_RESET_IN_PROGRESS")
                            .contains(fenced.getCode())) {
                return ledger.status(runId);
            }
            ledger.refuseResumeIntent(
                    runId,
                    resumeEvent,
                    failure instanceof CdsImportException known
                            ? known.getCode()
                            : failure instanceof SecurityException
                                    ? "ACCESS_REVOKED"
                                    : "IMPORT_EXECUTION_FAILED");
            if (failure instanceof SecurityException) {
                ledger.authorizationStopped(runId, epoch);
                deliver(runId, epoch, coordinator);
                return ledger.status(runId);
            }
            recordFailure(runId, epoch, currentPatient, currentUnit, failure);
        } catch (Error fatal) {
            // Allocate no failure graph or durable writes on a resource-exhausted worker.
            fatalResume.set(attempt);
            throw fatal;
        } finally {
            if (waits != null) waits.close();
        }
        // A fatal Error is deliberately not caught; the supervisor later reconciles durable state.
        deliver(runId, epoch, coordinator);
        return ledger.status(runId);
    }

    /** One release attempt under a new verified owner; its outcome is recorded with the run. */
    private long releaseMaintenance(String runId) {
        long epoch = ledger.claimReporting(runId);
        CdsImportMaintenanceService.ReleaseStatus released =
                maintenance.reconcileCompletedRelease(safety);
        if (released == CdsImportMaintenanceService.ReleaseStatus.RELEASED)
            ledger.maintenanceReleaseReconciled(runId, epoch);
        else if (released == CdsImportMaintenanceService.ReleaseStatus.REQUIRES_RECONCILIATION)
            ledger.maintenanceReleaseFailed(runId, epoch, null);
        else ledger.maintenanceReleaseDeferred(runId, epoch, released.name());
        ledger.maintenanceReleaseRetryAttempted(runId, epoch);
        return epoch;
    }

    private void settleRelease(String runId, long epoch, CdsImportMaintenanceService.Owner owner) {
        if (owner.releaseVerified()) ledger.maintenanceReleaseReconciled(runId, epoch);
        else ledger.maintenanceReleaseDeferred(runId, epoch, "GLOBAL_HOLDS_REMAIN");
    }

    private void deliver(String runId, long epoch) {
        try {
            results.generate(runId, epoch);
        } catch (IOException | RuntimeException deliveryFailure) {
            reportFailure(runId, epoch, deliveryFailure);
        }
    }

    private void deliver(String runId, long epoch, CdsImportCoordinatorService.Owner coordinator) {
        try {
            results.generate(runId, epoch, coordinator);
        } catch (IOException | RuntimeException deliveryFailure) {
            reportFailure(runId, epoch, deliveryFailure);
        }
    }

    private void reportFailure(String runId, long epoch, Exception failure) {
        String code =
                failure instanceof CdsImportException known
                        ? known.getCode()
                        : "IMPORT_REPORT_DELIVERY_FAILED";
        String detail = null;
        try {
            detail = failureEvidence.write(runId, epoch, failure);
        } catch (RuntimeException secondary) {
            if (secondary != failure) failure.addSuppressed(secondary);
        } catch (Error fatal) {
            fatal.addSuppressed(failure);
            throw fatal;
        }
        try {
            ledger.reportingFailureDiagnostic(runId, epoch, code, detail);
        } catch (RuntimeException secondary) {
            if (secondary != failure) failure.addSuppressed(secondary);
            LOG.error(
                    "CDS reporting diagnostics unavailable for run {} epoch {}: IMPORT_REPORT_FAILURE_EVIDENCE_UNAVAILABLE",
                    runId,
                    epoch);
        } catch (Error fatal) {
            fatal.addSuppressed(failure);
            throw fatal;
        }
    }

    private void recordFailure(
            String runId,
            long epoch,
            String affectedPatient,
            String affectedUnit,
            Exception failure) {
        String code =
                failure instanceof CdsImportException known
                        ? known.getCode()
                        : failure
                                        instanceof
                                        io.github.carlos_emr.carlos.demographic.cdsimport.support
                                                        .CdsInputException
                                                input
                                ? input.code()
                                : failure
                                                instanceof
                                                io.github.carlos_emr.carlos.commn.model
                                                                .CdsClinicalException
                                                        clinical
                                        ? clinical.code()
                                        : "IMPORT_EXECUTION_FAILED";
        if (affectedUnit == null && failure instanceof CdsImportException known)
            affectedUnit = known.getUnitKey();
        String sourcePath = failureSourcePath(runId, affectedUnit, failure);
        String evidence = failureEvidence.write(runId, epoch, failure);
        if (CdsImportLedgerService.MAINTENANCE_RELEASE_CODE.equals(code)
                && Set.of("COMPLETE", "DRY_RUN_COMPLETE").contains(ledger.status(runId).state())) {
            ledger.maintenanceReleaseFailed(runId, epoch, evidence);
            return;
        }
        if (!ledger.ownsAdmission(runId, epoch)) {
            ledger.preparationStopped(runId, epoch, code, evidence);
            return;
        }
        ledger.operational(runId, epoch, null, null, code);
        if (evidence == null)
            ledger.diagnostic(
                    runId,
                    epoch,
                    affectedPatient,
                    affectedUnit,
                    "WARNING",
                    "IMPORT_FAILURE_EVIDENCE_UNAVAILABLE",
                    "OBSERVABILITY",
                    null,
                    "Bounded operational failure evidence could not be delivered; the original outcome remains authoritative",
                    null,
                    false);
        boolean uncertain =
                failure instanceof CdsImportException known && known.isOutcomeUnknown()
                        || code.contains("RECONCILIATION")
                        || code.startsWith("TARGET_")
                        || code.startsWith("REFERENCED_FILE_");
        boolean cancelled =
                Set.of("IMPORT_CANCELLED", "CDS_INPUT_CANCELLED", "DOCUMENT_PUBLICATION_CANCELLED")
                                .contains(code)
                        || Thread.currentThread().isInterrupted();
        CdsImportJobDto job = ledger.status(runId);
        if (!ledger.isSealed(runId)) {
            if (evidence != null)
                ledger.diagnostic(
                        runId,
                        epoch,
                        affectedPatient,
                        affectedUnit,
                        "INFO",
                        "IMPORT_FAILURE_EVIDENCE",
                        "OBSERVABILITY",
                        sourcePath,
                        "Protected bounded operational failure evidence is available",
                        evidence,
                        false);
            ledger.endPreflight(
                    runId,
                    epoch,
                    cancelled ? "CANCELLED_BEFORE_WRITE" : "FAILED_BEFORE_WRITE",
                    code,
                    sourcePath);
            ledger.release(runId, epoch);
            return;
        }
        ledger.diagnostic(
                runId,
                epoch,
                affectedPatient,
                affectedUnit,
                "ERROR",
                code,
                "EXECUTION",
                sourcePath,
                uncertain
                        ? "Import requires durable outcome reconciliation"
                        : "Import stopped; inspect protected source and unit results",
                evidence,
                true);
        String after = "";
        while (true) {
            List<CdsImportPatientDto> page = ledger.patients(runId, after, 100);
            if (page.isEmpty()) break;
            for (CdsImportPatientDto patient : page) {
                if (!CdsImportLedgerService.FINAL_PATIENT.contains(patient.state())) {
                    ledger.markIncomplete(
                            runId,
                            epoch,
                            patient.patientKey(),
                            patient.patientKey().equals(affectedPatient),
                            cancelled,
                            uncertain
                                    && (affectedPatient == null
                                            || patient.patientKey().equals(affectedPatient)));
                }
                after = patient.patientKey();
            }
        }
        ledger.finish(runId, epoch);
    }

    private String failureSourcePath(String runId, String unit, Exception failure) {
        String path = null;
        if (failure
                instanceof
                io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsInputException input)
            path = input.sourceXPath();
        else if (failure
                instanceof io.github.carlos_emr.carlos.commn.model.CdsClinicalException clinical)
            path = clinical.field();
        if ((path == null || path.isBlank()) && unit != null) {
            try {
                path = planning.work(runId, ledger.unitStatus(runId, unit)).record().sourceXPath();
            } catch (IOException | RuntimeException unavailable) {
                /* Exact unit key remains in durable diagnostics if a source locator cannot be read. */
            }
        }
        return path == null || path.isBlank() || path.length() > 2048 ? null : path;
    }

    /** Only local stall checkpoints participate in the atomic unit; no owner SQL or nested transaction. */
    CdsImportReceiptDto executeUnit(
            String run,
            long epoch,
            String unit,
            CdsImportUnitService.Work work,
            Runnable attemptCheckpoint) {
        try (var control = fields.controlEveryCheckpoint(attemptCheckpoint)) {
            attemptCheckpoint.run();
            return units.execute(
                    run,
                    epoch,
                    unit,
                    () -> {
                        attemptCheckpoint.run();
                        var receipt = work.write();
                        attemptCheckpoint.run();
                        return receipt;
                    },
                    previous -> {
                        attemptCheckpoint.run();
                        boolean verified = nativeRecords.verify(previous);
                        // A real target mismatch retains its reconciliation precedence.
                        if (verified) attemptCheckpoint.run();
                        return verified;
                    });
        }
    }

    /** Physical owner polling applies only outside clinical unit transactions. */
    private CdsImportExecutionControl ioControl(
            String run,
            long epoch,
            CdsImportCoordinatorService.Owner coordinator,
            CdsImportMaintenanceService.Owner owner,
            Runnable attemptCheckpoint) {
        return new CdsImportExecutionControl(
                run, epoch, coordinator, nanoTime, attemptCheckpoint, fields, owner);
    }

    /**
     * The attempt's one stall window ({@code cds.import.maxDurationMillis}). Every snapshot read,
     * parse, plan row, preparation, verification read and unit callback of the attempt is a
     * checkpoint of it, so an attempt that keeps making progress runs to its end however long
     * it takes, and no scope can start a fresh clock to hide a silent gap. A worker that was
     * silent for the whole window stops at its next checkpoint with {@code
     * IMPORT_WORKER_STALLED}, an operational failure the same run resumes from. A statement that
     * only waits for the database is not a checkpoint: the attempt binds this window to its
     * statement waits, which end with the same code once the window has passed.
     */
    private CdsImportStallWindow attemptWindow() {
        return new CdsImportStallWindow(configuration.limits().stallWindowMillis(), nanoTime);
    }

    private record ResumeAttempt(String run, long event) {}
}
