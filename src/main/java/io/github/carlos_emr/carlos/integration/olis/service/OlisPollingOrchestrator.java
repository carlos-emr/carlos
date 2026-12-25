/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.service;

import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollLockDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollRunDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisProviderPollStateDao;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.model.OlisAlertEvent;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisPollLock;
import io.github.carlos_emr.carlos.integration.olis.model.OlisPollRun;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisFailureCause;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Cluster-safe distributed-lease polling orchestrator for OntarioMD OLIS HL7 v2.5.1
 * practitioner ({@code Z04}) and facility ({@code Z06}) inbox polling.
 *
 * <p>Key operational invariants:</p>
 * <ul>
 *   <li>Guarded by {@link OlisFeatureAvailability} ({@code billregion=ON}); executes zero DB
 *       queries outside Ontario.</li>
 *   <li>Acquires {@code OLIS_HL7_POLL} lease atomically via {@link OlisPollLockDao#tryAcquireLease},
 *       renews the lease before EVERY target via {@link OlisPollLockDao#renewLease} (halting
 *       remaining targets immediately as {@code PARTIAL} if lease ownership is lost mid-batch),
 *       and releases the lease in {@code finally}.</li>
 *   <li>Every run ends in {@code olis_poll_run}: one that an error stops becomes {@code FAILED} at once,
 *       one that a stopped server leaves behind when the next poll starts, and both are counted.</li>
 *   <li>Follows HL7 {@code DSC} continuation pointers bounded by {@code maxPagesPerTarget}.</li>
 *   <li>Advances {@code olis_provider_poll_state.last_poll_timestamp} strictly AFTER the
 *       transaction committing the ingested reports succeeds.</li>
 *   <li>Updates {@code olis_config.consecutive_failure_count} (resetting to {@code 0} on recovery)
 *       and emits {@link OlisAlertEvent} alerts ({@code POLL_OUTAGE}, {@code AUTH_FAILURE},
 *       {@code TLS_OR_SIGNATURE_ERROR}) when failures reach {@code outage_alert_threshold}.</li>
 * </ul>
 *
 * @since 2026-12-20
 */
public class OlisPollingOrchestrator {

    /** Default lease TTL for a poll cycle. */
    public static final Duration DEFAULT_LEASE_DURATION = Duration.ofMinutes(10);

    /** Default maximum HL7 {@code DSC} continuation pages per target per run. */
    public static final int DEFAULT_MAX_PAGES_PER_TARGET = 20;

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final OlisFeatureAvailability featureAvailability;
    private final OlisConfigDao configDao;
    private final OlisProviderPollStateDao pollStateDao;
    private final OlisPollLockDao pollLockDao;
    private final OlisPollRunDao pollRunDao;
    private final OlisQueryGateway queryGateway;
    private final OlisAuditLogService auditLogService;
    private final SecurityInfoManager securityInfoManager;
    private final TransactionTemplate requiresNewTx;
    private final Clock clock;
    private final String nodeId;
    private final int maxPagesPerTarget;
    private final java.util.concurrent.atomic.AtomicReference<OlisPollIngestionCallback> ingestionCallbackRef =
            new java.util.concurrent.atomic.AtomicReference<>();

    /**
     * Constructs the OLIS polling orchestrator.
     *
     * @param featureAvailability OlisFeatureAvailability Ontario-only guard
     * @param configDao           OlisConfigDao singleton configuration DAO
     * @param pollStateDao        OlisProviderPollStateDao provider/facility polling target DAO
     * @param pollLockDao         OlisPollLockDao distributed lease lock DAO
     * @param pollRunDao          OlisPollRunDao poll run history DAO
     * @param queryGateway        OlisQueryGateway HL7 SOAP query gateway
     * @param auditLogService     OlisAuditLogService alert/audit service
     * @param securityInfoManager SecurityInfoManager RBAC evaluator
     * @param transactionManager  PlatformTransactionManager Spring transaction manager
     * @param clock               Clock UTC clock
     */
    public OlisPollingOrchestrator(
            OlisFeatureAvailability featureAvailability,
            OlisConfigDao configDao,
            OlisProviderPollStateDao pollStateDao,
            OlisPollLockDao pollLockDao,
            OlisPollRunDao pollRunDao,
            OlisQueryGateway queryGateway,
            OlisAuditLogService auditLogService,
            SecurityInfoManager securityInfoManager,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this(featureAvailability, configDao, pollStateDao, pollLockDao, pollRunDao, queryGateway,
                auditLogService, securityInfoManager, transactionManager, clock,
                "node-" + UUID.randomUUID().toString().substring(0, 8),
                DEFAULT_MAX_PAGES_PER_TARGET,
                (payload, target, actor) -> OlisPollIngestionCallback.IngestionPageSummary.EMPTY);
    }

    /**
     * Constructs the OLIS polling orchestrator with explicit node ID, page cap, and ingestion callback.
     *
     * @param featureAvailability OlisFeatureAvailability Ontario-only guard
     * @param configDao           OlisConfigDao singleton configuration DAO
     * @param pollStateDao        OlisProviderPollStateDao provider/facility polling target DAO
     * @param pollLockDao         OlisPollLockDao distributed lease lock DAO
     * @param pollRunDao          OlisPollRunDao poll run history DAO
     * @param queryGateway        OlisQueryGateway HL7 SOAP query gateway
     * @param auditLogService     OlisAuditLogService alert/audit service
     * @param securityInfoManager SecurityInfoManager RBAC evaluator
     * @param transactionManager  PlatformTransactionManager Spring transaction manager
     * @param clock               Clock UTC clock
     * @param nodeId              String cluster node identifier prefix
     * @param maxPagesPerTarget   int bounded DSC continuation pages per target
     * @param ingestionCallback   OlisPollIngestionCallback HL7 ingestion callback seam
     */
    public OlisPollingOrchestrator(
            OlisFeatureAvailability featureAvailability,
            OlisConfigDao configDao,
            OlisProviderPollStateDao pollStateDao,
            OlisPollLockDao pollLockDao,
            OlisPollRunDao pollRunDao,
            OlisQueryGateway queryGateway,
            OlisAuditLogService auditLogService,
            SecurityInfoManager securityInfoManager,
            PlatformTransactionManager transactionManager,
            Clock clock,
            String nodeId,
            int maxPagesPerTarget,
            OlisPollIngestionCallback ingestionCallback) {
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.pollStateDao = Objects.requireNonNull(pollStateDao, "pollStateDao");
        this.pollLockDao = Objects.requireNonNull(pollLockDao, "pollLockDao");
        this.pollRunDao = Objects.requireNonNull(pollRunDao, "pollRunDao");
        this.queryGateway = Objects.requireNonNull(queryGateway, "queryGateway");
        this.auditLogService = Objects.requireNonNull(auditLogService, "auditLogService");
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        Objects.requireNonNull(transactionManager, "transactionManager");
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = Objects.requireNonNull(clock, "clock");
        this.nodeId = Objects.requireNonNull(nodeId, "nodeId");
        this.maxPagesPerTarget = Math.max(1, Math.min(maxPagesPerTarget, 100));
        this.ingestionCallbackRef.set(Objects.requireNonNull(ingestionCallback, "ingestionCallback"));
    }

    /**
     * Installs or replaces the HL7 ingestion callback seam (used by Batch 10b wiring).
     *
     * @param ingestionCallback OlisPollIngestionCallback ingestion callback
     */
    public void setIngestionCallback(OlisPollIngestionCallback ingestionCallback) {
        this.ingestionCallbackRef.set(Objects.requireNonNull(ingestionCallback, "ingestionCallback"));
    }

    /**
     * Executes a scheduled OLIS polling cycle. Returns {@code null} immediately with zero database
     * queries when running outside Ontario ({@code billregion != ON}).
     *
     * @return OlisPollRun persisted run record, or {@code null} outside Ontario
     */
    public OlisPollRun runScheduledPoll() {
        if (!featureAvailability.isAvailable()) {
            return null;
        }
        return executePoll(OlisPollRun.TriggerType.SCHEDULED, "SYSTEM");
    }

    /**
     * Executes a manual administrator-triggered OLIS polling cycle after enforcing
     * {@code _admin.olis w}.
     *
     * @param loggedInInfo LoggedInInfo authenticated administrator session
     * @return OlisPollRun persisted run record, or {@code null} outside Ontario
     * @throws SecurityException if caller lacks {@code _admin.olis w}
     */
    public OlisPollRun runManualPoll(LoggedInInfo loggedInInfo) {
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, OlisPrivileges.ADMIN_OLIS, "w", null)) {
            throw new SecurityException("missing required sec object (_admin.olis)");
        }
        if (!featureAvailability.isAvailable()) {
            return null;
        }
        return executePoll(OlisPollRun.TriggerType.MANUAL, loggedInInfo.getLoggedInProviderNo());
    }

    private OlisPollRun executePoll(OlisPollRun.TriggerType triggerType, String actor) {
        String safeActor = (actor == null || actor.isBlank()) ? "SYSTEM" : actor.trim();
        Instant startedAt = clock.instant();

        OlisConfig config = requiresNewTx.execute(status -> configDao.findSingleton().orElse(null));
        if (config == null || !config.isEnabled() || !config.isHl7SoapEnabled()) {
            if (triggerType == OlisPollRun.TriggerType.MANUAL) {
                return recordTerminalRun(triggerType, safeActor, startedAt, OlisPollRun.RunStatus.DISABLED,
                        null, "OLIS HL7 SOAP polling is disabled");
            }
            return null;
        }

        String leaseOwner = nodeId + ":" + UUID.randomUUID();
        boolean acquired = Boolean.TRUE.equals(requiresNewTx.execute(
                status -> pollLockDao.tryAcquireLease(
                        OlisPollLock.DEFAULT_LOCK_NAME, leaseOwner, clock.instant(), DEFAULT_LEASE_DURATION, safeActor)));
        if (!acquired) {
            return recordTerminalRun(triggerType, safeActor, startedAt, OlisPollRun.RunStatus.SKIPPED_LOCKED,
                    "LEASE_HELD", "Another node holds the OLIS_HL7_POLL lease");
        }

        OlisPollRun run = null;
        RunTotals totals = new RunTotals();
        try {
            closeInterruptedRuns(safeActor);
            run = createRunningRecord(triggerType, safeActor, startedAt);
            pollTargets(totals, leaseOwner, safeActor);

            OlisPollRun.RunStatus finalStatus =
                    determineFinalStatus(totals.leaseLost, totals.targetsPolled, totals.targetsFailed);
            String summary = buildRunSummary(finalStatus, totals.leaseLost, totals.lastErrorCategory);
            OlisPollRun completed = finalizeRun(run, finalStatus, totals, summary, safeActor);
            updateHealthAndEmitAlerts(finalStatus, totals.lastErrorCategory, safeActor);
            return completed;
        } catch (RuntimeException failure) {
            LOGGER.warn("OLIS polling run failed: {}", failure.getClass().getSimpleName());
            return closeFailedRun(run, totals, triggerType, startedAt, safeActor, failure);
        } finally {
            releasePollLease(leaseOwner, safeActor);
        }
    }

    private void pollTargets(RunTotals totals, String leaseOwner, String actor) {
        List<OlisProviderPollState> targets = requiresNewTx.execute(status -> pollStateDao.findEnabledTargets());
        if (targets == null) {
            return;
        }
        for (OlisProviderPollState target : targets) {
            if (!renewPollLease(leaseOwner, actor)) {
                totals.leaseLost = true;
                totals.lastErrorCategory = "LEASE_LOST";
                LOGGER.warn("OLIS polling lost lease ownership mid-batch; halting remaining targets");
                return;
            }

            totals.targetsPolled++;
            try {
                TargetPollOutcome targetOutcome = pollSingleTarget(target, leaseOwner, actor);
                totals.reportsReceived += targetOutcome.received();
                totals.reportsIngested += targetOutcome.ingested();
                totals.reportsDuplicate += targetOutcome.duplicate();
                if (targetOutcome.leaseLost()) {
                    totals.leaseLost = true;
                    totals.lastErrorCategory = "LEASE_LOST";
                    LOGGER.warn("OLIS polling lost lease ownership mid-continuation; halting remaining targets");
                    return;
                }
            } catch (RuntimeException ex) {
                totals.targetsFailed++;
                totals.lastErrorCategory = resolveErrorCategory(ex);
                markTargetFailed(target.getId(), totals.lastErrorCategory, actor);
                LOGGER.warn("OLIS polling target failed [category={}]: {}",
                        totals.lastErrorCategory, ex.getClass().getSimpleName());
            }
        }
    }

    /**
     * Ends the runs that a stopped server or a lost database connection left as {@code RUNNING}. The caller holds
     * the lease, so none of them is still at work. However many there are, they count as one failure.
     */
    private void closeInterruptedRuns(String actor) {
        Integer closed = requiresNewTx.execute(status -> {
            List<OlisPollRun> interrupted = pollRunDao.findRunning();
            Instant now = clock.instant();
            for (OlisPollRun run : interrupted) {
                run.setStatus(OlisPollRun.RunStatus.FAILED.name());
                run.setCompletedAt(now);
                run.setErrorCategory("RUN_INTERRUPTED");
                run.setErrorSummary("The run was interrupted before it could finish");
                run.setLastUpdateUser(actor);
                run.setLastUpdateDate(now);
                pollRunDao.saveOrUpdate(run);
            }
            return interrupted.size();
        });
        if (closed != null && closed > 0) {
            updateHealthAndEmitAlerts(OlisPollRun.RunStatus.FAILED, "RUN_INTERRUPTED", actor);
        }
    }

    /** Ends a run that an error outside a single target stopped, and counts it. */
    private OlisPollRun closeFailedRun(
            OlisPollRun run,
            RunTotals totals,
            OlisPollRun.TriggerType triggerType,
            Instant startedAt,
            String actor,
            RuntimeException failure) {
        String summary = "The run stopped because of an error in CARLOS or its database";
        try {
            totals.lastErrorCategory = "POLL_RUN_FAILURE";
            OlisPollRun closed = run == null
                    ? recordTerminalRun(triggerType, actor, startedAt, OlisPollRun.RunStatus.FAILED,
                            totals.lastErrorCategory, summary)
                    : finalizeRun(run, OlisPollRun.RunStatus.FAILED, totals, summary, actor);
            updateHealthAndEmitAlerts(OlisPollRun.RunStatus.FAILED, totals.lastErrorCategory, actor);
            return closed;
        } catch (RuntimeException databaseStillFails) {
            // The next poll closes the row; the caller has to see what went wrong first.
            failure.addSuppressed(databaseStillFails);
            throw failure;
        }
    }

    private void releasePollLease(String leaseOwner, String actor) {
        try {
            requiresNewTx.execute(status -> pollLockDao.releaseLease(
                    OlisPollLock.DEFAULT_LOCK_NAME, leaseOwner, clock.instant(), actor));
        } catch (RuntimeException ex) {
            // It runs out by itself, and this must not hide the error that stopped the run.
            LOGGER.warn("OLIS polling lease could not be released: {}", ex.getClass().getSimpleName());
        }
    }

    private boolean renewPollLease(String leaseOwner, String actor) {
        return Boolean.TRUE.equals(requiresNewTx.execute(
                status -> pollLockDao.renewLease(
                        OlisPollLock.DEFAULT_LOCK_NAME,
                        leaseOwner,
                        clock.instant(),
                        DEFAULT_LEASE_DURATION,
                        actor)));
    }

    private static final String CONTINUATION_ENVELOPE_PREFIX = "CONT_V1:";
    private static final int MAX_CONTINUATION_COLUMN_LEN = 1024;

    private TargetPollOutcome pollSingleTarget(OlisProviderPollState target, String leaseOwner, String actor) {
        Instant windowStart = target.getLastPollTimestamp();
        DecodedContinuation initialContinuation = decodeContinuation(target.getContinuationPointer(), clock.instant());
        Instant windowEnd = initialContinuation.windowEnd();
        String continuation = initialContinuation.rawPointer();
        int totalReceived = 0;
        int totalIngested = 0;
        int totalDuplicate = 0;
        boolean leaseLost = false;

        for (int page = 0; page < maxPagesPerTarget; page++) {
            if (page > 0 && !renewPollLease(leaseOwner, actor)) {
                leaseLost = true;
                break;
            }
            OlisHl7QueryRequest request = buildTargetQuery(target, windowStart, windowEnd, continuation);
            OlisSoapResponse response = queryGateway.executeSystemPollQuery(request, actor);
            if (!response.success()) {
                throw new OlisTransportException(
                        response.faultCategory() != null ? response.faultCategory() : "SOAP_FAULT",
                        response.faultCode() != null ? response.faultCode() : "SOAP_FAULT",
                        "OLIS SOAP polling target returned a SOAP fault");
            }

            // Execute report ingestion inside its own transaction and commit BEFORE advancing watermark.
            OlisPollIngestionCallback.IngestionPageSummary rawSummary = requiresNewTx.execute(status -> {
                OlisPollIngestionCallback.IngestionPageSummary s =
                        ingestionCallbackRef.get().ingestResponsePage(response.hl7ResponsePayload(), target, actor);
                return s != null ? s : OlisPollIngestionCallback.IngestionPageSummary.EMPTY;
            });
            OlisPollIngestionCallback.IngestionPageSummary pageSummary =
                    rawSummary != null ? rawSummary : OlisPollIngestionCallback.IngestionPageSummary.EMPTY;

            totalReceived += pageSummary.reportsReceived();
            totalIngested += pageSummary.reportsIngested();
            totalDuplicate += pageSummary.reportsDuplicate();
            continuation = (pageSummary.continuationPointer() == null
                    || pageSummary.continuationPointer().isBlank())
                    ? null : pageSummary.continuationPointer().trim();

            // Watermark and continuation pointer persist strictly AFTER ingestion transaction committed.
            final String persistedPointer = encodeContinuation(continuation, windowEnd);
            final boolean finishedTarget = (continuation == null);
            requiresNewTx.executeWithoutResult(status -> {
                OlisProviderPollState fresh = pollStateDao.find(target.getId());
                if (fresh != null) {
                    fresh.setContinuationPointer(persistedPointer);
                    if (finishedTarget) {
                        fresh.setLastPollTimestamp(windowEnd);
                        fresh.setLastRunStatus("SUCCESS");
                        fresh.setLastErrorCategory(null);
                    } else {
                        fresh.setLastRunStatus("IN_PROGRESS");
                    }
                    fresh.setLastUpdateUser(actor);
                    fresh.setLastUpdateDate(clock.instant());
                    pollStateDao.saveOrUpdate(fresh);
                }
            });

            if (finishedTarget) {
                break;
            }
        }
        return new TargetPollOutcome(totalReceived, totalIngested, totalDuplicate, leaseLost);
    }

    private record DecodedContinuation(Instant windowEnd, String rawPointer) {
    }

    private static DecodedContinuation decodeContinuation(String stored, Instant fallbackWindowEnd) {
        if (stored == null || stored.isBlank()) {
            return new DecodedContinuation(fallbackWindowEnd, null);
        }
        String trimmed = stored.trim();
        if (trimmed.startsWith(CONTINUATION_ENVELOPE_PREFIX)) {
            int sep = trimmed.indexOf('|', CONTINUATION_ENVELOPE_PREFIX.length());
            if (sep > CONTINUATION_ENVELOPE_PREFIX.length() && sep + 1 < trimmed.length()) {
                try {
                    long epochMs = Long.parseLong(
                            trimmed.substring(CONTINUATION_ENVELOPE_PREFIX.length(), sep));
                    String raw = trimmed.substring(sep + 1).trim();
                    if (!raw.isEmpty()) {
                        return new DecodedContinuation(Instant.ofEpochMilli(epochMs), raw);
                    }
                } catch (NumberFormatException ignored) {
                    // Fall through to treat stored value as raw continuation pointer
                }
            }
        }
        return new DecodedContinuation(fallbackWindowEnd, trimmed);
    }

    private static String encodeContinuation(String rawPointer, Instant windowEnd) {
        if (rawPointer == null || rawPointer.isBlank()) {
            return null;
        }
        String encoded = CONTINUATION_ENVELOPE_PREFIX + windowEnd.toEpochMilli() + "|" + rawPointer.trim();
        if (encoded.length() <= MAX_CONTINUATION_COLUMN_LEN) {
            return encoded;
        }
        return rawPointer.trim();
    }

    private OlisHl7QueryRequest buildTargetQuery(
            OlisProviderPollState target,
            Instant windowStart,
            Instant windowEnd,
            String continuationPointer) {
        String normalizedScope = target.getScopeType() == null
                ? ""
                : target.getScopeType().trim().toUpperCase(Locale.ROOT);
        if (OlisProviderPollState.SCOPE_FACILITY_Z06.equals(normalizedScope)) {
            return OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z06)
                    .facilityId(target.getLicenseNumber())
                    .forProvider(target.getProviderNo())
                    .startTimestamp(windowStart)
                    .endTimestamp(windowEnd)
                    .continuationPointer(continuationPointer)
                    .build();
        }
        return OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z04)
                .practitioner(target.getLicenseNumber(), target.getLicenseType())
                .forProvider(target.getProviderNo())
                .startTimestamp(windowStart)
                .endTimestamp(windowEnd)
                .continuationPointer(continuationPointer)
                .build();
    }

    private void markTargetFailed(Long targetId, String errorCategory, String actor) {
        String safeCategory = sanitizeErrorCategory(errorCategory);
        requiresNewTx.executeWithoutResult(status -> {
            OlisProviderPollState fresh = pollStateDao.find(targetId);
            if (fresh != null) {
                fresh.setLastRunStatus("FAILED");
                fresh.setLastErrorCategory(safeCategory);
                fresh.setLastUpdateUser(actor);
                fresh.setLastUpdateDate(clock.instant());
                pollStateDao.saveOrUpdate(fresh);
            }
        });
    }

    private void updateHealthAndEmitAlerts(
            OlisPollRun.RunStatus finalStatus, String errorCategory, String actor) {
        Instant now = clock.instant();
        String safeCategory = sanitizeErrorCategory(errorCategory);
        AlertDecision decision = requiresNewTx.execute(status -> {
            OlisConfig cfg = configDao.findSingletonForUpdate().orElse(null);
            if (cfg == null) {
                return null;
            }
            if (finalStatus == OlisPollRun.RunStatus.SUCCESS) {
                cfg.setConsecutiveFailureCount(0);
                cfg.setLastSuccessAt(now);
                cfg.setLastFailureCategory(null);
                cfg.setLastUpdateUser(actor);
                cfg.setLastUpdateDate(now);
                configDao.saveOrUpdate(cfg);
                return null;
            }
            int nextCount = cfg.getConsecutiveFailureCount() + 1;
            cfg.setConsecutiveFailureCount(nextCount);
            cfg.setLastFailureAt(now);
            cfg.setLastFailureCategory(safeCategory);
            cfg.setLastUpdateUser(actor);
            cfg.setLastUpdateDate(now);
            configDao.saveOrUpdate(cfg);

            int threshold = Math.max(1, cfg.getOutageAlertThreshold());
            if (nextCount >= threshold) {
                OlisAlertEvent.AlertType alertType = mapAlertType(safeCategory);
                OlisAlertEvent.Severity severity = (alertType == OlisAlertEvent.AlertType.TLS_OR_SIGNATURE_ERROR
                        || alertType == OlisAlertEvent.AlertType.AUTH_FAILURE
                        || nextCount >= threshold)
                        ? OlisAlertEvent.Severity.CRITICAL
                        : OlisAlertEvent.Severity.WARNING;
                return new AlertDecision(alertType, severity, nextCount);
            }
            return null;
        });

        if (decision != null) {
            auditLogService.recordAlert(
                    decision.type(),
                    decision.severity(),
                    "OLIS polling consecutive failures reached " + decision.consecutiveFailures()
                            + " (category=" + (safeCategory != null ? safeCategory : "POLL_FAILURE")
                            + (OlisFailureCause.inWords(safeCategory).isEmpty()
                                    ? "" : ": " + OlisFailureCause.inWords(safeCategory)) + ")",
                    actor);
        }
    }

    private OlisPollRun createRunningRecord(OlisPollRun.TriggerType triggerType, String actor, Instant startedAt) {
        return requiresNewTx.execute(status -> {
            OlisPollRun run = new OlisPollRun();
            run.setTriggerType(triggerType.name());
            run.setTriggeredByProvider(actor);
            run.setStartedAt(startedAt);
            run.setStatus(OlisPollRun.RunStatus.RUNNING.name());
            run.setLastUpdateUser(actor);
            run.setLastUpdateDate(startedAt);
            return pollRunDao.saveOrUpdate(run);
        });
    }

    private OlisPollRun finalizeRun(
            OlisPollRun run,
            OlisPollRun.RunStatus status,
            RunTotals totals,
            String errorSummary,
            String actor) {
        Instant completedAt = clock.instant();
        String safeCategory = sanitizeErrorCategory(totals.lastErrorCategory);
        String safeSummary = sanitizeErrorSummary(errorSummary);
        return requiresNewTx.execute(txStatus -> {
            run.setCompletedAt(completedAt);
            run.setStatus(status.name());
            run.setTargetsPolled(totals.targetsPolled);
            run.setReportsReceived(totals.reportsReceived);
            run.setReportsIngested(totals.reportsIngested);
            run.setReportsDuplicate(totals.reportsDuplicate);
            run.setTargetsFailed(totals.targetsFailed);
            run.setErrorCategory(safeCategory);
            run.setErrorSummary(safeSummary);
            run.setLastUpdateUser(actor);
            run.setLastUpdateDate(completedAt);
            return pollRunDao.saveOrUpdate(run);
        });
    }

    private OlisPollRun recordTerminalRun(
            OlisPollRun.TriggerType triggerType,
            String actor,
            Instant startedAt,
            OlisPollRun.RunStatus status,
            String errorCategory,
            String errorSummary) {
        Instant now = clock.instant();
        String safeCategory = sanitizeErrorCategory(errorCategory);
        String safeSummary = sanitizeErrorSummary(errorSummary);
        return requiresNewTx.execute(txStatus -> {
            OlisPollRun run = new OlisPollRun();
            run.setTriggerType(triggerType.name());
            run.setTriggeredByProvider(actor);
            run.setStartedAt(startedAt);
            run.setCompletedAt(now);
            run.setStatus(status.name());
            run.setErrorCategory(safeCategory);
            run.setErrorSummary(safeSummary);
            run.setLastUpdateUser(actor);
            run.setLastUpdateDate(now);
            return pollRunDao.saveOrUpdate(run);
        });
    }

    private static OlisPollRun.RunStatus determineFinalStatus(
            boolean leaseLost, int targetsPolled, int targetsFailed) {
        if (leaseLost) {
            return OlisPollRun.RunStatus.PARTIAL;
        }
        if (targetsFailed == 0) {
            return OlisPollRun.RunStatus.SUCCESS;
        }
        if (targetsFailed < targetsPolled) {
            return OlisPollRun.RunStatus.PARTIAL;
        }
        return OlisPollRun.RunStatus.FAILED;
    }

    private static String buildRunSummary(
            OlisPollRun.RunStatus status, boolean leaseLost, String lastErrorCategory) {
        if (leaseLost) {
            return "Polling halted early because distributed lease renewal failed";
        }
        if (status == OlisPollRun.RunStatus.SUCCESS) {
            return null;
        }
        String safeCategory = sanitizeErrorCategory(lastErrorCategory);
        return sanitizeErrorSummary("Polling completed with status " + status.name()
                + (safeCategory != null ? " (" + safeCategory + ")" : ""));
    }

    private static String resolveErrorCategory(RuntimeException ex) {
        if (ex instanceof OlisTransportException tex && tex.getErrorCategory() != null) {
            String safe = sanitizeErrorCategory(tex.getErrorCategory());
            if (safe != null) {
                return safe;
            }
        }
        return "POLL_TARGET_FAILURE";
    }

    private static String sanitizeErrorCategory(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        StringBuilder sb = new StringBuilder(Math.min(trimmed.length(), 64));
        for (int i = 0; i < trimmed.length() && sb.length() < 64; i++) {
            char ch = trimmed.charAt(i);
            if ((ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z')
                    || (ch >= '0' && ch <= '9') || ch == '_' || ch == '-' || ch == '.' || ch == ':') {
                sb.append(ch);
            }
        }
        return sb.isEmpty() ? null : sb.toString();
    }

    private static String sanitizeErrorSummary(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        StringBuilder sb = new StringBuilder(Math.min(raw.length(), 255));
        for (int i = 0; i < raw.length() && sb.length() < 255; i++) {
            char ch = raw.charAt(i);
            if (ch >= 0x20 && ch != 0x7F) {
                sb.append(ch);
            }
        }
        String cleaned = sb.toString().trim();
        return cleaned.isEmpty() ? null : cleaned;
    }

    private static OlisAlertEvent.AlertType mapAlertType(String errorCategory) {
        if (OlisFailureCause.isCertificateProblem(errorCategory)) {
            return OlisAlertEvent.AlertType.TLS_OR_SIGNATURE_ERROR;
        }
        if ("AUTH_FAILURE".equals(errorCategory) || "UNAUTHORIZED".equals(errorCategory)) {
            return OlisAlertEvent.AlertType.AUTH_FAILURE;
        }
        return OlisAlertEvent.AlertType.POLL_OUTAGE;
    }

    /** What one run has done so far. */
    private static final class RunTotals {
        private int targetsPolled;
        private int targetsFailed;
        private int reportsReceived;
        private int reportsIngested;
        private int reportsDuplicate;
        private boolean leaseLost;
        private String lastErrorCategory;
    }

    private record TargetPollOutcome(int received, int ingested, int duplicate, boolean leaseLost) {
    }

    private record AlertDecision(OlisAlertEvent.AlertType type, OlisAlertEvent.Severity severity, int consecutiveFailures) {
    }
}
