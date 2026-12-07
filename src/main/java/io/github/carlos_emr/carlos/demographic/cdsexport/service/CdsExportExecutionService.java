/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportLeaseDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportState;
import io.github.carlos_emr.carlos.demographic.cdsexport.engine.CdsExportRunControl;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportControlOutcomeUnknownException;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportDatabaseUnavailableException;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportOwnerFencedException;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportReviewException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.demographic.cds.cli.CdsProcessLogging;
import java.io.IOException;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * One read-only export attempt, usable by the browser dispatcher or an explicit foreground CLI.
 * Lease-fenced metadata, current authorization and finite work remain separate from clinical
 * completion. Engines checkpoint all bounded I/O/render phases; a stalled/expired attempt can never
 * publish after another owner claims it. No placeholder clinical engine is registered.
 */
@Service
public class CdsExportExecutionService {
    private static final Logger LOG = LogManager.getLogger(CdsExportExecutionService.class);
    private final CdsExportLedgerService ledger;
    private final CdsExportAccessService access;
    private final CdsExportConfigurationService configuration;
    private final CdsExportEngineRegistry engines;
    private final java.util.function.Supplier<java.util.concurrent.ScheduledExecutorService>
            schedulers;
    private final AtomicBoolean fatal = new AtomicBoolean();
    private final java.util.concurrent.Semaphore attempt = new java.util.concurrent.Semaphore(1);

    @org.springframework.beans.factory.annotation.Autowired
    public CdsExportExecutionService(
            CdsExportLedgerService ledger,
            CdsExportAccessService access,
            CdsExportConfigurationService configuration,
            CdsExportEngineRegistry engines) {
        this(
                ledger,
                access,
                configuration,
                engines,
                () ->
                        java.util.concurrent.Executors.newSingleThreadScheduledExecutor(
                                work -> {
                                    var thread = new Thread(work, "cds-export-execution-lease");
                                    thread.setDaemon(true);
                                    return thread;
                                }));
    }

    CdsExportExecutionService(
            CdsExportLedgerService ledger,
            CdsExportAccessService access,
            CdsExportConfigurationService configuration,
            CdsExportEngineRegistry engines,
            java.util.function.Supplier<java.util.concurrent.ScheduledExecutorService> schedulers) {
        this.ledger = ledger;
        this.access = access;
        this.configuration = configuration;
        this.engines = engines;
        this.schedulers = schedulers;
    }

    public boolean supervisionStopped() {
        return fatal.get();
    }

    /**
     * False means waiting/unclaimed, not failed or complete. Unknown control outcomes propagate to
     * the supervisor.
     */
    public boolean execute(String runId) {
        if (fatal.get()) throw new CdsExportControlOutcomeUnknownException();
        if (!attempt.tryAcquire()) return false;
        try {
            return ownedExecution(runId);
        } finally {
            attempt.release();
        }
    }

    private boolean ownedExecution(String runId) {
        if (fatal.get()) throw new CdsExportControlOutcomeUnknownException();
        io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportJobDocumentDto document;
        try {
            document = ledger.document(runId);
        } catch (IllegalStateException malformed) {
            if (!java.util.Set.of(
                            "CDS_EXPORT_JOB_DOCUMENT_INVALID", "CDS_EXPORT_JOB_BINDING_INVALID")
                    .contains(malformed.getMessage() == null ? "" : malformed.getMessage()))
                throw malformed;
            ledger.rejectUnreadableIntent(runId);
            LOG.warn(
                    "CDS_EXPORT_JOB_DOCUMENT_INVALID run={} {}",
                    runId,
                    LogSafe.exceptionTrace(malformed));
            return true;
        }
        var engine = engines.find(document.command().profile());
        if (engine == null || !configuration.enabled()) return false;
        long maximumMillis = configuration.maxDurationMillis();
        // The lease is granted from the database clock the claim's last sending reads after it
        // locked the job, so that sending's start is when, at the latest, the lease began here.
        var claimed = new AtomicLong(System.nanoTime());
        Runnable claiming =
                io.github.carlos_emr.carlos.commn.dao.CdsExportStatementWaitReadSupport.observe(
                        new io.github.carlos_emr.carlos.commn.dao.CdsExportStatementWaitReadSupport
                                .Observer() {
                            @Override
                            public long waiting(long waitedMillis) {
                                claimed.set(System.nanoTime());
                                return 0;
                            }

                            @Override
                            public long before() {
                                claimed.set(System.nanoTime());
                                return 0;
                            }
                        });
        CdsExportLeaseDto lease;
        try {
            lease = ledger.claim(runId, engine.compatibilityDigest());
        } finally {
            claiming.run();
        }
        if (lease == null) return false;
        stalledAttempt.set(null);
        stallSettled.set(null);
        try (var control = new Control(lease, maximumMillis, claimed.get())) {
            control.startHeartbeat();
            access.requireScope(lease.document().actor(), lease.document().command());
            engine.execute(lease, control);
            if (!ledger.status(runId).state().terminal()) {
                control.checkpoint();
                stop(lease, CdsExportState.FAILED, "CDS_EXPORT_ENGINE_DID_NOT_PUBLISH");
            }
        } catch (CdsExportOwnerFencedException retired) {
            if (stalledAttempt.get() == lease) {
                // This attempt was declared stalled. Whichever thread gets there first (the
                // heartbeat that saw the silence, or this returning engine thread) records the
                // one outcome a stall has; the other finds it recorded and changes nothing.
                finishUninterrupted(() -> recordStall(lease));
            } else
                // Retire only our own expired generation. A successor or publication remains
                // authoritative; it must never be overwritten by the returning old worker.
                finishUninterrupted(
                        () -> {
                            if (ledger.retireExpiredLease(lease))
                                LOG.warn(
                                        "CDS_EXPORT_EXECUTION_LEASE_EXPIRED run={} epoch={}",
                                        runId,
                                        lease.epoch());
                        });
        } catch (CdsExportControlOutcomeUnknownException unknown) {
            fatal.set(true);
            throw unknown;
        } catch (CancellationException interrupted) {
            // release() distinguishes a durable cancel request from stopping a foreground wait.
            finishUninterrupted(() -> ledger.release(lease));
        } catch (CdsExportReviewException review) {
            stop(lease, CdsExportState.REVIEW_REQUIRED, review.reason().code());
            technicalFailure(review);
            LOG.warn(
                    "CDS_EXPORT_REVIEW_REQUIRED run={} epoch={} code={} {}",
                    runId,
                    lease.epoch(),
                    review.reason().code(),
                    LogSafe.exceptionTrace(review));
        } catch (SecurityException denied) {
            stop(lease, CdsExportState.REVIEW_REQUIRED, "CDS_EXPORT_ACCESS_CHANGED");
            technicalFailure(denied);
        } catch (
                io.github.carlos_emr.carlos.demographic.cdsexport.support
                                .CdsExportMappingReviewException
                        review) {
            stop(lease, CdsExportState.REVIEW_REQUIRED, "CDS_EXPORT_UNMAPPED_DATA");
            technicalFailure(review);
            LOG.warn(
                    "CDS_EXPORT_REVIEW_REQUIRED run={} epoch={} code=CDS_EXPORT_UNMAPPED_DATA {}",
                    runId,
                    lease.epoch(),
                    LogSafe.exceptionTrace(review));
        } catch (IOException failed) {
            if (Thread.currentThread().isInterrupted())
                finishUninterrupted(() -> ledger.release(lease));
            else {
                // A genuine storage failure is the only thing that ends an export for its size.
                // It is a failure, under its own code, with nothing published or truncated, and
                // the job can be resumed once the storage is fixed.
                String code = storageFailure(failed);
                stop(lease, CdsExportState.FAILED, code);
                technicalFailure(failed);
                LOG.error(
                        "{} run={} epoch={} {}",
                        code,
                        runId,
                        lease.epoch(),
                        LogSafe.exceptionTrace(failed));
            }
        } catch (RuntimeException failed) {
            if (Thread.currentThread().isInterrupted())
                finishUninterrupted(() -> ledger.release(lease));
            else {
                // A database that stayed unreachable is a failure of that resource, under its
                // own code; nothing was published, and the job can be resumed.
                String code =
                        CdsExportDatabaseUnavailableException.lost(failed)
                                ? DATABASE_UNAVAILABLE
                                : "CDS_EXPORT_EXECUTION_FAILED";
                stop(lease, CdsExportState.FAILED, code);
                technicalFailure(failed);
                LOG.error(
                        "{} run={} epoch={} {}",
                        code,
                        runId,
                        lease.epoch(),
                        LogSafe.exceptionTrace(failed));
            }
        } catch (Error failed) {
            fatal.set(true);
            throw failed;
        }
        return true;
    }

    /** The staging store's free space fell below {@code cds.export.minimumFreeBytes}. */
    static final String DISK_RESERVE = "CDS_EXPORT_DISK_RESERVE";

    /** The file system refused a write for lack of space or quota. */
    static final String DISK_FULL = "CDS_EXPORT_DISK_FULL";

    /** Any other I/O failure. */
    static final String IO_FAILED = "CDS_EXPORT_IO_FAILED";

    /** The worker reached no checkpoint for the whole stall window. */
    static final String WORKER_STALLED = "CDS_EXPORT_WORKER_STALLED";

    /** The database stayed unreachable for a read and for every restart the read is allowed. */
    static final String DATABASE_UNAVAILABLE = CdsExportDatabaseUnavailableException.CODE;

    /**
     * The code of a storage failure: the store's own reserve refusal by its exact fixed code, the
     * operating system's out-of-space or quota refusal wherever it sits in the cause chain, and
     * otherwise the general I/O failure. Only these fixed codes are ever recorded; an exception's
     * own text is not.
     */
    static String storageFailure(IOException failed) {
        if (DISK_RESERVE.equals(failed.getMessage())) return DISK_RESERVE;
        // An I/O failure that carries a lost database connection is the database's, not the
        // storage's.
        if (CdsExportDatabaseUnavailableException.lost(failed)) return DATABASE_UNAVAILABLE;
        var seen = new java.util.HashSet<Throwable>();
        for (Throwable cause = failed; cause != null && seen.add(cause); cause = cause.getCause()) {
            String text =
                    cause instanceof java.nio.file.FileSystemException file
                                    && file.getReason() != null
                            ? file.getReason()
                            : cause.getMessage();
            if (text != null
                    && (text.contains("No space left on device")
                            || text.contains("Disk quota exceeded")
                            || text.contains("There is not enough space on the disk")))
                return DISK_FULL;
        }
        return IO_FAILED;
    }

    /**
     * How long after the last successful renewal a renewal that failed for a transient database
     * reason is retried instead of ending the attempt: the lease the last renewal granted, less
     * one heartbeat interval so the owner stops before another worker may claim the job. A test
     * shortens it; no export changes it.
     */
    long renewalWindowNanos =
            java.util.concurrent.TimeUnit.SECONDS.toNanos(CdsExportLedgerService.LEASE_SECONDS - 20);

    /**
     * True when a lease renewal failed for a reason that passes: the database could not be
     * reached for a moment, a statement or lock wait ran out, a transaction could not be opened
     * or committed. A fenced or cancelled attempt, a lease another owner holds and every other
     * failure are not: they are answers, not outages.
     */
    static boolean transientRenewalFailure(RuntimeException failure) {
        if (failure instanceof CdsExportOwnerFencedException
                || failure instanceof CancellationException
                || failure instanceof CdsExportControlOutcomeUnknownException) return false;
        if (CdsExportDatabaseUnavailableException.lost(failure)) return true;
        var seen = new java.util.HashSet<Throwable>();
        for (Throwable cause = failure; cause != null && seen.add(cause); cause = cause.getCause())
            if (cause instanceof org.springframework.dao.TransientDataAccessException
                    || cause instanceof org.springframework.dao.RecoverableDataAccessException
                    || cause instanceof org.springframework.transaction.TransactionTimedOutException
                    || cause instanceof org.springframework.transaction.TransactionSystemException
                    || cause instanceof jakarta.persistence.LockTimeoutException
                    || cause instanceof jakarta.persistence.PessimisticLockException
                    || cause instanceof jakarta.persistence.QueryTimeoutException
                    || cause instanceof java.sql.SQLTransientException) return true;
        return false;
    }

    /** The attempt whose engine thread was declared stalled; null for a healthy attempt. */
    private final java.util.concurrent.atomic.AtomicReference<CdsExportLeaseDto> stalledAttempt =
            new java.util.concurrent.atomic.AtomicReference<>();

    /** The stalled attempt whose outcome the ledger has answered for; guards one record. */
    private final java.util.concurrent.atomic.AtomicReference<CdsExportLeaseDto> stallSettled =
            new java.util.concurrent.atomic.AtomicReference<>();

    /**
     * Ends a stalled attempt as FAILED under {@link #WORKER_STALLED}, from whichever thread calls
     * first. A lease that is still live is stopped; one that already expired is retired under the
     * same code, so the outcome does not depend on when the engine thread returns. A successor
     * generation or a publication stays authoritative, and a stalled attempt can never publish:
     * the ledger has cleared its ownership.
     *
     * @return true when this call recorded the outcome
     */
    private boolean recordStall(CdsExportLeaseDto lease) {
        synchronized (stallSettled) {
            if (stallSettled.get() == lease) return false;
            boolean recorded;
            try {
                ledger.stop(lease, CdsExportState.FAILED, WORKER_STALLED);
                recorded = true;
            } catch (CdsExportOwnerFencedException expired) {
                recorded =
                        ledger.retireExpiredLease(lease, CdsExportState.FAILED, WORKER_STALLED);
            }
            // The ledger answered: this attempt's outcome is settled, by this call or by a
            // successor generation or publication that is authoritative instead.
            stallSettled.set(lease);
            // Loud, once per attempt: the run and its outcome only.
            if (recorded)
                LOG.error(
                        "CDS_EXPORT_WORKER_STALLED run={} epoch={} state=FAILED",
                        lease.runId(),
                        lease.epoch());
            return recorded;
        }
    }

    /** The CLI disables framework logging; this channel accepts only the bounded metadata projection. */
    private static void technicalFailure(Throwable failure) {
        LogManager.getLogger("carlos.cds.safeTechnical")
                .error(
                        "CDS_TECHNICAL: {}",
                        new String(
                                CdsProcessLogging.failureSummary(failure, false),
                                java.nio.charset.StandardCharsets.UTF_8));
    }

    private void stop(CdsExportLeaseDto lease, CdsExportState state, String code) {
        finishUninterrupted(
                () -> {
                    try {
                        ledger.stop(lease, state, code);
                    } catch (CdsExportOwnerFencedException expired) {
                        if (ledger.retireExpiredLease(lease))
                            LOG.warn(
                                    "CDS_EXPORT_EXECUTION_LEASE_EXPIRED run={} epoch={}",
                                    lease.runId(),
                                    lease.epoch());
                    }
                });
    }

    /**
     * Interrupt state is restored; only the short metadata retirement may proceed with it
     * temporarily clear.
     */
    private void finishUninterrupted(Runnable completion) {
        boolean interrupted = Thread.interrupted();
        try {
            completion.run();
        } catch (CdsExportOwnerFencedException retired) {
            /* A newer durable outcome is authoritative. */
        } catch (RuntimeException unknown) {
            fatal.set(true);
            LOG.error("CDS export control outcome is unknown: CDS_EXPORT_CONTROL_OUTCOME_UNKNOWN");
            throw new CdsExportControlOutcomeUnknownException();
        } catch (Error failed) {
            fatal.set(true);
            throw failed;
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    private final class Control implements CdsExportRunControl, AutoCloseable {
        private final CdsExportLeaseDto lease;
        private final long started = System.nanoTime(), maximumNanos;
        private final AtomicLong lastProbe = new AtomicLong(started - 1_000_000_000L);

        /**
         * When the engine thread last passed a checkpoint. {@code cds.export.maxDurationMillis}
         * bounds the time since then and nothing else: it is a stall detector, not a budget. A
         * worker that keeps reaching checkpoints is alive and is never stopped for how long its
         * roster takes; a worker that reaches none for that long is treated as dead, and its
         * attempt ends FAILED under {@code CDS_EXPORT_WORKER_STALLED} whether or not the thread
         * ever returns. Only the heartbeat thread can observe that, because the engine thread's
         * own checkpoint is the proof of life.
         */
        private final AtomicLong alive = new AtomicLong(started);

        private final AtomicBoolean stalled = new AtomicBoolean();

        /** Set by each heartbeat; the engine thread seals its finished-chart checkpoint then. */
        private final AtomicBoolean checkpointDue = new AtomicBoolean();

        /**
         * When this attempt's lease was last granted, by this process's clock: the start of the
         * sending that claimed it, then of each renewal that committed. The database granted the
         * lease from its own clock after that start, so the lease counted from here never outlasts
         * the database's, however long a sending waited.
         */
        private final AtomicLong renewed;
        private final java.util.concurrent.atomic.AtomicReference<RuntimeException>
                heartbeatFailure = new java.util.concurrent.atomic.AtomicReference<>();
        private final java.util.concurrent.ScheduledExecutorService heartbeat;

        /** Restores the thread's previous wait observer when this attempt closes. */
        private final Runnable waits;

        Control(CdsExportLeaseDto lease, long maximumMillis, long granted) {
            this.lease = lease;
            // A window of any length: a longer one than nanoseconds can count is never reached.
            maximumNanos = java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(maximumMillis);
            renewed = new AtomicLong(granted);
            heartbeat = schedulers.get();
            waits =
                    io.github.carlos_emr.carlos.commn.dao.CdsExportStatementWaitReadSupport
                            .observe(this::waiting);
        }

        /**
         * A statement of this attempt waited its deadline without an answer and is about to be
         * sent again. A wait is not a checkpoint: it proves nothing about the worker, so the
         * stall window keeps running and ends an attempt that only ever waits. The wait itself
         * ends here as soon as the attempt has ended (a cancel, a failed heartbeat, the stall).
         *
         * @return the stall window in milliseconds: no single wait needs to outlast it
         */
        private long waiting(long waitedMillis) {
            if (Thread.currentThread().isInterrupted())
                throw new CancellationException("CDS_EXPORT_WAIT_INTERRUPTED");
            if (fatal.get()) throw new CdsExportControlOutcomeUnknownException();
            var failed = heartbeatFailure.get();
            if (failed != null) throw failed;
            return maximumNanos / 1_000_000L;
        }

        void startHeartbeat() {
            // Metadata only: this thread never joins a clinical snapshot or carries a
            // captured authorization grant. It is also the stall detector: when the engine
            // thread has passed no checkpoint for the configured time, it stops renewing.
            heartbeat.scheduleWithFixedDelay(
                    () -> {
                        try {
                            local(false);
                            renew(() -> ledger.checkpoint(lease));
                            checkpointDue.set(true);
                        } catch (RuntimeException failed) {
                            heartbeatFailure.compareAndSet(null, failed);
                            // The engine thread cannot record its own silence: this thread does,
                            // at once and again on every beat until the ledger has it, so the job
                            // ends in one visible state instead of being claimed and restarted.
                            if (stalled.get())
                                try {
                                    recordStall(lease);
                                } catch (RuntimeException unrecorded) {
                                    LOG.error(
                                            "CDS_EXPORT_WORKER_STALLED run={} epoch={} outcome"
                                                    + " not recorded yet {}",
                                            lease.runId(),
                                            lease.epoch(),
                                            LogSafe.exceptionTrace(unrecorded));
                                }
                        } catch (Error failed) {
                            fatal.set(true);
                            heartbeatFailure.compareAndSet(
                                    null, new CdsExportControlOutcomeUnknownException());
                            throw failed;
                        }
                    },
                    20,
                    20,
                    java.util.concurrent.TimeUnit.SECONDS);
        }

        @Override
        public void close() {
            heartbeat.shutdownNow();
            waits.run();
            closeVerified();
        }

        @Override
        public void checkpoint() {
            if (TransactionSynchronizationManager.isActualTransactionActive())
                throw new IllegalStateException("CDS_EXPORT_AMBIENT_TRANSACTION_REFUSED");
            if (probe(true)) renew(() -> ledger.checkpoint(lease));
        }

        /**
         * The checkpoint's checks and lease renewal, so a cancellation ends the wait within a
         * second, without the proof of life: the stall window keeps running and ends an attempt
         * that only ever waits, as it does for a statement's wait.
         */
        @Override
        public void waitCheckpoint() {
            if (TransactionSynchronizationManager.isActualTransactionActive())
                throw new IllegalStateException("CDS_EXPORT_AMBIENT_TRANSACTION_REFUSED");
            if (probe(false)) renew(() -> ledger.checkpoint(lease));
        }

        /**
         * Renews the lease. A renewal waits for a slow database (its statements are sent again,
         * each time with twice the wait, see {@link
         * io.github.carlos_emr.carlos.commn.dao.CdsExportStatementWaitReadSupport#writing}), but
         * only while the lease the last successful renewal granted is still valid: each wait is
         * cut to what that lease has left, and when nothing is left the renewal ends and so does
         * this owner ({@link #renewing}). A renewal that fails for a transient database reason
         * does not end a healthy export either while that lease is valid: the next heartbeat or
         * checkpoint renews it again. Only a lease that is actually lost ends this owner, as
         * before: the ledger's fence (another owner, a cancellation, our own expiry), or, when
         * renewals keep failing or waiting for the whole lease, its expiry, which ends the
         * attempt as an expired lease under that code.
         */
        private void renew(Runnable renewal) {
            // The start of the renewal's last sending: the lease it grants begins after it.
            var sending = new AtomicLong(System.nanoTime());
            Runnable restore =
                    io.github.carlos_emr.carlos.commn.dao.CdsExportStatementWaitReadSupport.observe(
                            new io.github.carlos_emr.carlos.commn.dao
                                    .CdsExportStatementWaitReadSupport.Observer() {
                                @Override
                                public long waiting(long waitedMillis) {
                                    return renewing(waitedMillis, sending);
                                }

                                // Bounded from its first sending: the lease may have little left.
                                @Override
                                public long before() {
                                    return renewing(0, sending);
                                }
                            });
            try {
                renewal.run();
                // The heartbeat and the engine thread both renew; the later grant counts.
                renewed.accumulateAndGet(sending.get(), Math::max);
            } catch (RuntimeException failed) {
                if (!transientRenewalFailure(failed)) throw failed;
                if (System.nanoTime() - renewed.get() >= renewalWindowNanos) throw exhausted();
                // The run and the failure's type only; never its text.
                LOG.warn(
                        "CDS_EXPORT_LEASE_RENEWAL_RETRY run={} epoch={} failure={}",
                        lease.runId(),
                        lease.epoch(),
                        failed.getClass().getSimpleName());
            } finally {
                restore.run();
            }
        }

        /**
         * A renewal's sending is about to be sent, first or again: the attempt's own checks
         * ({@link #waiting}), then the lease. The wait is cut to what the lease the last
         * successful renewal granted has left (its 120 s less one beat); when nothing is left
         * the renewal ends here, the owner is fenced at once and the attempt ends as an expired
         * lease, as when renewals fail for the whole lease.
         *
         * @return the longest the sending may wait, in milliseconds
         */
        private long renewing(long waitedMillis, AtomicLong sending) {
            long window = waiting(waitedMillis);
            long left = renewalWindowNanos - (System.nanoTime() - renewed.get());
            if (left <= 0) throw exhausted();
            sending.set(System.nanoTime());
            return Math.min(window, Math.max(1, left / 1_000_000L));
        }

        /** The lease the last renewal granted has run out: this owner is fenced. */
        private CdsExportOwnerFencedException exhausted() {
            LOG.warn(
                    "CDS_EXPORT_LEASE_RENEWAL_EXHAUSTED run={} epoch={}",
                    lease.runId(),
                    lease.epoch());
            return new CdsExportOwnerFencedException();
        }

        @Override
        public boolean checkpointDue() {
            return checkpointDue.getAndSet(false);
        }

        @Override
        public void captureCheckpoint() {
            if (!TransactionSynchronizationManager.isActualTransactionActive()
                    || !TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
                throw new IllegalStateException("CDS_EXPORT_READ_CAPTURE_TRANSACTION_REQUIRED");
            }
            if (probe(true)) renew(() -> ledger.captureCheckpoint(lease));
        }

        /** @param proof true when the call proves the engine thread is alive (not a wait) */
        private boolean probe(boolean proof) {
            local(true, proof);
            long now = System.nanoTime();
            long previous = lastProbe.get();
            return now - previous >= 1_000_000_000L && lastProbe.compareAndSet(previous, now);
        }

        /**
         * The cheap local checks of every checkpoint.
         *
         * @param engine true on the engine thread, whose checkpoint is the proof of life; false
         *     on the heartbeat thread, which is the one that can see the engine has stalled
         */
        private void local(boolean engine) {
            local(engine, engine);
        }

        /**
         * @param proof true when the engine thread's call is proof of life (a checkpoint, not a
         *     wait); ignored on the heartbeat thread
         */
        private void local(boolean engine, boolean proof) {
            if (Thread.currentThread().isInterrupted())
                throw new CancellationException("CDS_EXPORT_WAIT_INTERRUPTED");
            if (fatal.get()) throw new CdsExportControlOutcomeUnknownException();
            var failed = heartbeatFailure.get();
            // The heartbeat keeps trying to record a stall; every other failure is final here.
            if (failed != null && (engine || !stalled.get())) throw failed;
            configuration.requireEnabled();
            long now = System.nanoTime();
            if (engine) {
                if (proof) alive.set(now);
                return;
            }
            if (stalled.get() || now - alive.get() > maximumNanos) {
                // Once per attempt; the run and times only, never a patient.
                if (stalled.compareAndSet(false, true))
                    LOG.warn(
                            "CDS_EXPORT_WORKER_STALLED run={} epoch={} silentMillis={}"
                                    + " attemptMillis={}",
                            lease.runId(),
                            lease.epoch(),
                            (now - alive.get()) / 1_000_000L,
                            (now - started) / 1_000_000L);
                // A stall is sticky: a worker that was silent for the whole window does not
                // resume, even if it reaches a checkpoint later. The heartbeat stops renewing
                // and records the attempt as FAILED under CDS_EXPORT_WORKER_STALLED; the engine
                // thread, if it ever returns, is fenced at its next checkpoint and can publish
                // nothing.
                stalledAttempt.set(lease);
                throw new CdsExportOwnerFencedException();
            }
        }

        /**
         * The current patient's session or re-authorization pass, or null (checks are then
         * answered fresh, one transaction each).
         */
        private CdsExportPatientAuthorization session;

        private CdsExportPatientAuthorization session(int patient) {
            var sessions = group;
            if (sessions != null) return sessions.get(patient);
            var current = session;
            return current != null && current.patient() == patient ? current : null;
        }

        /**
         * The sessions of the open patient file of charts linked by Merge Records, one per chart
         * in the order the group was opened (the head first), or null outside a group.
         */
        private java.util.LinkedHashMap<Integer, CdsExportPatientAuthorization> group;

        /** The checked capture reads of each chart of the open group. */
        private java.util.Map<Integer, CdsExportVerifiedCaptures> groupVerified;

        /**
         * A refusal of a check of one chart of the open group, naming the chart so that the
         * whole patient file is held; outside a group the refusal is returned unchanged.
         */
        private SecurityException grouped(int chart, SecurityException refused) {
            if (group == null
                    || refused
                            instanceof
                            io.github.carlos_emr.carlos.demographic.cdsexport.support
                                    .CdsExportMergedChartAccessException) return refused;
            return new io.github.carlos_emr.carlos.demographic.cdsexport.support
                    .CdsExportMergedChartAccessException(chart, refused);
        }

        @Override
        public void beginGroup(java.util.List<Integer> charts) {
            outsideCapture();
            discardGroup();
            var sessions = new java.util.LinkedHashMap<Integer, CdsExportPatientAuthorization>();
            var reads = new java.util.HashMap<Integer, CdsExportVerifiedCaptures>();
            group = sessions;
            groupVerified = reads;
            // Each chart's own opening pass, exactly as if it were exported alone.
            for (int chart : java.util.List.copyOf(charts)) {
                if (sessions.containsKey(chart))
                    throw new IllegalStateException("CDS_EXPORT_SESSION_ACTIVE");
                try {
                    sessions.put(chart, new CdsExportPatientAuthorization(chart, fresh()));
                } catch (SecurityException refused) {
                    throw grouped(chart, refused);
                }
                reads.put(chart, new CdsExportVerifiedCaptures(chart));
            }
        }

        @Override
        public void endGroup() {
            var sessions = group;
            // The file's last read is done: nothing replays past this point.
            closeGroupVerified();
            if (sessions == null) throw new IllegalStateException("CDS_EXPORT_SESSION_NOT_STARTED");
            try {
                outsideCapture();
                // Every chart's closing pass: a right revoked for any of them while the file was
                // read holds the whole file.
                for (var entry : sessions.entrySet()) {
                    if (!entry.getValue().session())
                        throw new IllegalStateException("CDS_EXPORT_SESSION_NOT_STARTED");
                    try {
                        entry.getValue().finish();
                    } catch (SecurityException refused) {
                        throw grouped(entry.getKey(), refused);
                    }
                }
            } finally {
                group = null;
            }
        }

        @Override
        public void discardGroup() {
            group = null;
            closeGroupVerified();
        }

        private void closeGroupVerified() {
            var reads = groupVerified;
            groupVerified = null;
            if (reads == null) return;
            for (var current : reads.values())
                try {
                    current.close();
                } catch (java.io.UncheckedIOException uncleared) {
                    heartbeatFailure.compareAndSet(
                            null, new IllegalStateException("CDS_EXPORT_SESSION_CLEANUP_FAILED"));
                    LOG.warn("CDS_EXPORT_SESSION_CLEANUP_FAILED run={}", lease.runId());
                }
        }

        /** The live checks of this attempt's actor and command. */
        private CdsExportPatientAuthorization.Fresh fresh() {
            return new CdsExportPatientAuthorization.Live(
                    access, lease.document().actor(), lease.document().command());
        }

        /** The current patient's checked capture reads; zeroed when its session ends. */
        private CdsExportVerifiedCaptures verified;

        @Override
        public void beginPatient(int patient) {
            outsideCapture();
            discardGroup();
            closeVerified();
            session = null;
            // The opening pass: every fixed gate, from the live database, before any read.
            session = new CdsExportPatientAuthorization(patient, fresh());
            verified = new CdsExportVerifiedCaptures(patient);
        }

        @Override
        public void endPatient(int patient) {
            var current = session(patient);
            session = null;
            // The patient's last read is done: nothing replays past this point.
            closeVerified();
            if (current == null || !current.session())
                throw new IllegalStateException("CDS_EXPORT_SESSION_NOT_STARTED");
            outsideCapture();
            current.finish();
        }

        @Override
        public void discardPatient() {
            session = null;
            closeVerified();
        }

        @Override
        public void beginAuthorizationPass(int patient) {
            outsideCapture();
            // A pass never replaces a session: that would drop the session's closing check.
            if (session != null || group != null)
                throw new IllegalStateException("CDS_EXPORT_SESSION_ACTIVE");
            session = CdsExportPatientAuthorization.pass(patient, fresh());
        }

        @Override
        public void endAuthorizationPass() {
            var current = session;
            if (current != null && current.session())
                throw new IllegalStateException("CDS_EXPORT_SESSION_ACTIVE");
            session = null;
        }

        @Override
        public CdsExportVerifiedCaptures verifiedCaptures(int patient) {
            var reads = groupVerified;
            if (reads != null) {
                var member = reads.get(patient);
                return member != null && member.usable() ? member : null;
            }
            var current = verified;
            return current != null && current.patient() == patient && current.usable()
                    ? current
                    : null;
        }

        private void closeVerified() {
            var current = verified;
            verified = null;
            if (current == null) return;
            try {
                current.close();
            } catch (java.io.UncheckedIOException uncleared) {
                // A stored replay member could not be erased. Sessions close inside finally
                // blocks, so the failure is raised at the worker's next checkpoint, where it
                // stops the job, and never in place of the failure that ended the patient.
                heartbeatFailure.compareAndSet(
                        null, new IllegalStateException("CDS_EXPORT_SESSION_CLEANUP_FAILED"));
                LOG.warn("CDS_EXPORT_SESSION_CLEANUP_FAILED run={}", lease.runId());
            }
        }

        /** Table names only; kept for this attempt and dropped with it. */
        private final java.util.Set<String> schemaProbes =
                java.util.concurrent.ConcurrentHashMap.newKeySet();

        @Override
        public java.util.Set<String> schemaProbes() {
            return schemaProbes;
        }

        private void outsideCapture() {
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new IllegalStateException("CDS_EXPORT_AUTHORIZATION_INSIDE_CAPTURE_REFUSED");
            }
            checkpoint();
        }

        @Override
        public void authorizePatient(int patient) {
            outsideCapture();
            var current = session(patient);
            try {
                if (current != null) current.patient(patient);
                else
                    access.requirePatient(
                            lease.document().actor(), lease.document().command(), patient);
            } catch (SecurityException refused) {
                throw grouped(patient, refused);
            }
        }

        @Override
        public void authorizePharmacy(int patient) {
            outsideCapture();
            var current = session(patient);
            try {
                if (current != null) current.pharmacy(patient);
                else
                    access.requirePharmacyRead(
                            lease.document().actor(), lease.document().command(), patient);
            } catch (SecurityException refused) {
                throw grouped(patient, refused);
            }
        }

        @Override
        public void authorizeCaseManagement(int patient) {
            outsideCapture();
            var current = session(patient);
            try {
                if (current != null) current.caseManagement(patient);
                else
                    access.requireCaseManagementRead(
                            lease.document().actor(), lease.document().command(), patient);
            } catch (SecurityException refused) {
                throw grouped(patient, refused);
            }
        }

        @Override
        public void authorizeNote(
                CdsCategory category,
                io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportNoteAccessDto
                        scope) {
            outsideCapture();
            var current = scope == null ? null : session(scope.patient());
            try {
                if (current != null) current.note(category, scope);
                else
                    access.requireNoteRead(
                            lease.document().actor(), lease.document().command(), category, scope);
            } catch (SecurityException refused) {
                if (scope == null) throw refused;
                throw grouped(scope.patient(), refused);
            }
        }

        @Override
        public boolean issueProgramReadable(int patient, CdsCategory category, String program) {
            outsideCapture();
            var current = session(patient);
            try {
                if (current != null) return current.issueProgram(patient, category, program);
                return access.canReadIssueProgram(
                        lease.document().actor(), lease.document().command(), category, patient,
                        program);
            } catch (SecurityException refused) {
                throw grouped(patient, refused);
            }
        }

        @Override
        public boolean restrictedProgramReadable(
                int patient, CdsCategory category, String program) {
            outsideCapture();
            var current = session(patient);
            try {
                if (current != null) return current.restrictedProgram(patient, category, program);
                return access.canReadRestrictedProgram(
                        lease.document().actor(), lease.document().command(), category, patient,
                        program);
            } catch (SecurityException refused) {
                throw grouped(patient, refused);
            }
        }

        @Override
        public boolean recordReadable(int patient, String object) {
            outsideCapture();
            var current = session(patient);
            try {
                if (current != null) return current.record(patient, object);
                return access.canReadRecordObject(
                        lease.document().actor(), lease.document().command(), patient, object);
            } catch (SecurityException refused) {
                throw grouped(patient, refused);
            }
        }

        @Override
        public boolean chartProgramReadable(int patient) {
            outsideCapture();
            try {
                return access.canReadChartProgram(
                        lease.document().actor(), lease.document().command(), patient);
            } catch (SecurityException refused) {
                throw grouped(patient, refused);
            }
        }

        @Override
        public void authorizeNotes(
                CdsCategory category,
                java.util.List<
                                io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                        .CdsExportNoteAccessDto>
                        scopes) {
            outsideCapture();
            var batch = java.util.List.copyOf(scopes);
            var current = batch.isEmpty() ? null : session(batch.getFirst().patient());
            try {
                if (current != null) {
                    current.notes(category, batch);
                    return;
                }
                access.requireNotesRead(
                        lease.document().actor(), lease.document().command(), category, batch);
            } catch (SecurityException refused) {
                if (batch.isEmpty()) throw refused;
                throw grouped(batch.getFirst().patient(), refused);
            }
        }

        @Override
        public io.github.carlos_emr.carlos.utility.LoggedInInfo authorizeRendering(int patient) {
            outsideCapture();
            try {
                return access.requireEformRendering(
                        lease.document().actor(), lease.document().command(), patient);
            } catch (SecurityException refused) {
                throw grouped(patient, refused);
            }
        }

        @Override
        public void authorizeCategory(
                int patient, CdsCategory category, boolean sensitiveLaboratory) {
            outsideCapture();
            var current = session(patient);
            try {
                if (current != null) current.category(patient, category, sensitiveLaboratory);
                else
                    access.requireCategory(
                            lease.document().actor(),
                            lease.document().command(),
                            patient,
                            category,
                            sensitiveLaboratory);
            } catch (SecurityException refused) {
                throw grouped(patient, refused);
            }
        }
    }
}
