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
import io.github.carlos_emr.carlos.integration.olis.parser.OlisParseException;
import io.github.carlos_emr.carlos.integration.olis.service.OlisPollIngestionCallback.IngestionPageSummary;
import io.github.carlos_emr.carlos.integration.olis.service.OlisPollIngestionCallback.MissingReport;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisFailureCause;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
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
 *   <li>A query starts at the newest {@code OBR-22} that was received, that moment included, because OLIS stamps
 *       reports with its own clock; when nothing is received the start stays. {@code last_poll_timestamp} holds it
 *       and moves only after every page of a period was stored.</li>
 *   <li>A target without a start is not polled: it is reported once and waits for an administrator.</li>
 *   <li>A practitioner's query covers at most a month at a time, because OLIS refuses more than 31 days.</li>
 *   <li>A report that cannot be read or stored does not stop the others. It raises one alert that names its order;
 *       one that could not be stored is asked for once more at the next poll. After that the start still waits as
 *       long as no newer report is in the inbox, because the database may be the cause.</li>
 *   <li>A continuation pointer ({@code DSC-1}) is good for ten minutes, so it is never kept for the next run.
 *       When OLIS no longer accepts one, the same query is sent again from its first page.</li>
 *   <li>The connection works as long as one target can be read. Polls that read none are counted in
 *       {@code olis_config.consecutive_failure_count}, and from {@code outage_alert_threshold} on each outage raises
 *       one {@link OlisAlertEvent} for each cause ({@code POLL_OUTAGE}, {@code AUTH_FAILURE},
 *       {@code TLS_OR_SIGNATURE_ERROR}). A target that fails as often while others are read raises its own.</li>
 * </ul>
 *
 * @since 2026-12-20
 */
public class OlisPollingOrchestrator {

    /**
     * Default lease TTL for a poll cycle, renewed before every query. It must not exceed the ten minutes that OLIS
     * keeps the rest of an answer: a run with a valid lease then never sends an older continuation pointer.
     */
    public static final Duration DEFAULT_LEASE_DURATION = Duration.ofMinutes(10);

    /** Pages of one answer after which a poll gives up: far more than any real answer has. */
    public static final int DEFAULT_MAX_PAGES_PER_QUERY = 10_000;

    /** Error category of a run that asked nobody, because no polling target is switched on. */
    public static final String NO_POLLING_TARGET = "NO_POLLING_TARGET";

    /** A day less than the 31 that OLIS allows for a practitioner, so that a clock change cannot exceed them. */
    private static final Duration LONGEST_PRACTITIONER_PERIOD = Duration.ofDays(30);

    /** Reports asked for at a time; after a refusal for size, a tenth of it and in the end one by one. */
    private static final int LARGEST_PAGE = 100;

    private static final Set<String> SIZE_REFUSALS =
            Set.of("SOAP_RESPONSE_TOO_LARGE", "OLIS_HL7_PAYLOAD_TOO_LARGE", "OLIS_HL7_SEGMENT_LIMIT");

    /** How OLIS may refuse a continuation pointer; its specification does not name the answer. */
    private static final Set<String> POINTER_REFUSALS =
            Set.of("HL7_APP_ERROR", "HL7_APP_REJECT", "HL7_NOT_ACKNOWLEDGED", "SOAP_FAULT");

    private static final String START_TIME_MISSING = "START_TIME_MISSING";
    private static final String REPORT_NOT_STORED = "REPORT_NOT_STORED";
    private static final DateTimeFormatter ALERT_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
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
    private final int maxPagesPerQuery;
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
                DEFAULT_MAX_PAGES_PER_QUERY,
                (payload, target, actor) -> IngestionPageSummary.EMPTY);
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
     * @param maxPagesPerQuery    int pages of one answer after which the poll gives up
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
            int maxPagesPerQuery,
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
        this.maxPagesPerQuery = Math.max(1, maxPagesPerQuery);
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
            String summary = buildRunSummary(finalStatus, totals);
            OlisPollRun completed = finalizeRun(run, finalStatus, totals, summary, safeActor);
            updateConnectionHealth(totals, safeActor);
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
        if (targets == null || targets.isEmpty()) {
            totals.lastErrorCategory = NO_POLLING_TARGET;
            return;
        }
        for (OlisProviderPollState target : targets) {
            if (!renewPollLease(leaseOwner, actor)) {
                totals.leaseLost = true;
                totals.lastErrorCategory = OlisPollRun.LEASE_LOST;
                LOGGER.warn("OLIS polling lost lease ownership mid-batch; halting remaining targets");
                return;
            }

            totals.targetsPolled++;
            try {
                if (target.getLastPollTimestamp() == null) {
                    reportMissingStart(target, totals, actor);
                } else {
                    pollSingleTarget(target, totals, leaseOwner, actor);
                }
            } catch (LeaseLostException lost) {
                totals.leaseLost = true;
                totals.lastErrorCategory = OlisPollRun.LEASE_LOST;
                LOGGER.warn("OLIS polling lost lease ownership within a target; halting remaining targets");
                return;
            } catch (RuntimeException ex) {
                totals.targetsFailed++;
                totals.lastErrorCategory = resolveErrorCategory(ex);
                totals.failedTargets.add(new FailedTarget(target, totals.lastErrorCategory));
                markTargetFailed(target.getId(), totals.lastErrorCategory);
                LOGGER.warn("OLIS polling target failed [category={}]: {}",
                        totals.lastErrorCategory, ex.getClass().getSimpleName());
            }
        }
    }

    /** OLIS refuses a query without a start time, so such a target waits until an administrator enters one. */
    private void reportMissingStart(OlisProviderPollState target, RunTotals totals, String actor) {
        markTargetFailed(target.getId(), START_TIME_MISSING);
        auditLogService.recordAlertOnce(OlisAlertEvent.AlertType.START_TIME_MISSING, OlisAlertEvent.Severity.WARNING,
                "OLIS reports of " + target.getLicenseType() + " " + target.getLicenseNumber()
                        + " are not downloaded: the start time of this polling target is missing.",
                actor);
        if (totals.targetsFailed == 0) {
            totals.lastErrorCategory = START_TIME_MISSING;
        }
        totals.targetsFailed++;
        totals.targetsWithoutStart++;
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
            countFailedPoll("RUN_INTERRUPTED", actor);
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
            countFailedPoll(totals.lastErrorCategory, actor);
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

    private void requireLease(String leaseOwner, String actor) {
        if (!renewPollLease(leaseOwner, actor)) {
            throw new LeaseLostException();
        }
    }

    /** Asks for everything since the start of a target, period by period, and moves the start with what came. */
    private void pollSingleTarget(
            OlisProviderPollState target, RunTotals totals, String leaseOwner, String actor) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        Instant start = target.getLastPollTimestamp();
        Instant periodStart = start;
        Set<MissingReport> missing = new LinkedHashSet<>();
        boolean askAgain = false;
        int storedBefore = totals.reportsIngested;
        String trouble = null;
        while (true) {
            Instant periodEnd = endOfPeriod(target, periodStart, now);
            List<IngestionPageSummary> pages = readPeriod(target, periodStart, periodEnd, totals, leaseOwner, actor);
            for (IngestionPageSummary page : pages) {
                for (MissingReport report : page.missing()) {
                    if (!missing.add(report)) {
                        continue;
                    }
                    trouble = report.readable() ? REPORT_NOT_STORED : "REPORT_UNREADABLE";
                    askAgain |= reportMissing(target, report, actor) && report.readable();
                    totals.reportsMissing++;
                    if (totals.targetsFailed == 0) {
                        // The cause of a target that failed says more, also for the outage alert.
                        totals.lastErrorCategory = trouble;
                    }
                }
            }
            boolean finished = !periodEnd.isBefore(now);
            Instant inInbox = newest(pages, OlisPollingOrchestrator::changeTimesInInbox, start, periodEnd);
            // A newer report in the inbox shows that the database takes reports; without one it may take none.
            long waiting = missing.stream().filter(report -> report.readable()
                    && (report.changedAt() == null || !report.changedAt().isBefore(inInbox))).count();
            if (finished && askAgain && waiting > 1 && totals.reportsIngested == storedBefore) {
                throw new OlisTransportException(REPORT_NOT_STORED, REPORT_NOT_STORED,
                        "None of the new OLIS reports could be stored");
            }
            Instant newStart = start;
            if (!askAgain) {
                newStart = waiting > 0 ? inInbox : newest(pages, IngestionPageSummary::changeTimes, start, periodEnd);
            }
            if (!saveProgress(target.getId(), start, newStart, finished, trouble, actor) || finished) {
                return;
            }
            start = newStart;
            // OLIS includes both ends, so the next period begins where this one ended, also when it was empty.
            periodStart = periodEnd;
            requireLease(leaseOwner, actor);
        }
    }

    /**
     * Raises an alert for a report that a target did not get into the inbox, unless there is one already.
     *
     * @return {@code true} if this poll of the target is the first to meet it
     */
    private boolean reportMissing(OlisProviderPollState target, MissingReport report, String actor) {
        String order = report.orderNumber().isEmpty() ? "without a number" : report.orderNumber();
        String changed = report.changedAt() == null
                ? "" : " (changed " + ALERT_TIME.format(report.changedAt().atZone(ZoneId.systemDefault())) + ")";
        return auditLogService.recordAlertOnce(OlisAlertEvent.AlertType.REPORT_MISSING, OlisAlertEvent.Severity.CRITICAL,
                "An OLIS report for " + target.getLicenseType() + " " + target.getLicenseNumber() + ", order "
                        + order.substring(0, Math.min(order.length(), 60)) + changed + ","
                        + (report.readable()
                                ? " could not be stored. The next poll asks for it once more; if it is still missing"
                                        + " then, look it up in OLIS."
                                : " could not be read and is not in the inbox. Look it up in OLIS."),
                actor);
    }

    private static Instant endOfPeriod(OlisProviderPollState target, Instant periodStart, Instant now) {
        Instant end = now;
        if (!isFacility(target) && periodStart.plus(LONGEST_PRACTITIONER_PERIOD).isBefore(now)) {
            end = periodStart.plus(LONGEST_PRACTITIONER_PERIOD);
        }
        return end.isBefore(periodStart) ? periodStart : end;
    }

    /**
     * The newest change up to the end of the period, but never earlier than the start. An order can bring along a
     * later change of one of its tests; taking that would skip what the next periods still have to ask for.
     */
    private static Instant newest(List<IngestionPageSummary> pages,
            Function<IngestionPageSummary, List<Instant>> changeTimes, Instant start, Instant periodEnd) {
        Instant newest = start;
        for (IngestionPageSummary page : pages) {
            for (Instant changeTime : changeTimes.apply(page)) {
                if (changeTime.isAfter(newest) && !changeTime.isAfter(periodEnd)) {
                    newest = changeTime;
                }
            }
        }
        return newest;
    }

    private static List<Instant> changeTimesInInbox(IngestionPageSummary page) {
        List<Instant> changeTimes = new ArrayList<>(page.changeTimes());
        page.missing().forEach(report -> changeTimes.remove(report.changedAt()));
        return changeTimes;
    }

    /**
     * Stores all reports of one period. The query is sent again from its first page when OLIS refuses a page pointer,
     * once, and with fewer reports to a page when an answer is too large. Reports that are in the inbox already are
     * recognised, so nothing is stored twice.
     */
    private List<IngestionPageSummary> readPeriod(OlisProviderPollState target, Instant periodStart, Instant periodEnd,
            RunTotals totals, String leaseOwner, String actor) {
        int pageSize = LARGEST_PAGE;
        boolean askedAgain = false;
        while (true) {
            try {
                return readPages(target, periodStart, periodEnd, pageSize, totals, leaseOwner, actor);
            } catch (PointerRefusedException refused) {
                if (askedAgain) {
                    throw refused.answer();
                }
                askedAgain = true;
            } catch (OlisTransportException | OlisParseException failure) {
                if (pageSize == 1 || !SIZE_REFUSALS.contains(resolveErrorCategory(failure))) {
                    throw failure;
                }
                pageSize /= 10;
            }
            requireLease(leaseOwner, actor);
        }
    }

    private List<IngestionPageSummary> readPages(OlisProviderPollState target, Instant periodStart, Instant periodEnd,
            int pageSize, RunTotals totals, String leaseOwner, String actor) {
        List<IngestionPageSummary> pages = new ArrayList<>();
        String pointer = null;
        for (int page = 0; page < maxPagesPerQuery; page++) {
            if (page > 0) {
                requireLease(leaseOwner, actor);
            }
            IngestionPageSummary summary = readPage(
                    target, buildTargetQuery(target, periodStart, periodEnd, pageSize, pointer), actor);
            totals.reportsReceived += summary.reportsReceived();
            totals.reportsIngested += summary.reportsIngested();
            totals.reportsDuplicate += summary.reportsDuplicate();
            pages.add(summary);
            pointer = summary.continuationPointer() == null || summary.continuationPointer().isBlank()
                    ? null : summary.continuationPointer().trim();
            if (pointer == null) {
                return pages;
            }
        }
        throw new OlisTransportException("TOO_MANY_PAGES", "TOO_MANY_PAGES",
                "The OLIS answer did not end within the allowed number of pages");
    }

    private IngestionPageSummary readPage(
            OlisProviderPollState target, OlisHl7QueryRequest request, String actor) {
        boolean furtherPage = request.getContinuationPointer() != null;
        IngestionPageSummary summary;
        try {
            OlisSoapResponse response = queryGateway.executeSystemPollQuery(request, actor);
            if (!response.success()) {
                throw new OlisTransportException(
                        response.faultCategory() != null ? response.faultCategory() : "SOAP_FAULT",
                        response.faultCode() != null ? response.faultCode() : "SOAP_FAULT",
                        "OLIS SOAP polling target returned a SOAP fault");
            }
            // Every report is committed by itself, before the start of the target moves.
            summary = ingestionCallbackRef.get().ingestResponsePage(response.hl7ResponsePayload(), target, actor);
        } catch (OlisTransportException refused) {
            if (furtherPage && POINTER_REFUSALS.contains(refused.getErrorCategory())) {
                throw new PointerRefusedException(refused);
            }
            throw refused;
        }
        if (summary == null) {
            return IngestionPageSummary.EMPTY;
        }
        if (furtherPage && summary.reportsReceived() == 0) {
            // OLIS gives a pointer only when there is more, so "nothing found" means that it lost the rest.
            throw new PointerRefusedException(new OlisTransportException("CONTINUATION_LOST", "CONTINUATION_LOST",
                    "OLIS announced a further page and then found nothing"));
        }
        return summary;
    }

    /**
     * Keeps how far a target was read, and why a report of it is missing, if one is.
     *
     * @return {@code false} if the target was removed or got another start meanwhile; that change is left alone
     */
    private boolean saveProgress(
            Long targetId, Instant knownStart, Instant newStart, boolean finished, String trouble, String actor) {
        return Boolean.TRUE.equals(requiresNewTx.execute(status -> {
            OlisProviderPollState fresh = pollStateDao.findForUpdate(targetId);
            if (fresh == null || !knownStart.equals(fresh.getLastPollTimestamp())) {
                return false;
            }
            fresh.setLastPollTimestamp(newStart);
            fresh.setContinuationPointer(null);
            fresh.setLastRunStatus(finished ? "SUCCESS" : "IN_PROGRESS");
            if (finished) {
                fresh.setLastErrorCategory(trouble);
                fresh.setLastUpdateUser(actor);
                fresh.setLastUpdateDate(clock.instant());
            }
            pollStateDao.saveOrUpdate(fresh);
            return true;
        }));
    }

    private static boolean isFacility(OlisProviderPollState target) {
        return target.getScopeType() != null
                && OlisProviderPollState.SCOPE_FACILITY_Z06.equals(target.getScopeType().trim().toUpperCase(Locale.ROOT));
    }

    private OlisHl7QueryRequest buildTargetQuery(
            OlisProviderPollState target,
            Instant windowStart,
            Instant windowEnd,
            int pageSize,
            String continuationPointer) {
        if (isFacility(target)) {
            return OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z06)
                    .facilityId(target.getLicenseNumber())
                    .forProvider(target.getProviderNo())
                    .startTimestamp(windowStart)
                    .endTimestamp(windowEnd)
                    .maxQuantity(pageSize)
                    .continuationPointer(continuationPointer)
                    .build();
        }
        return OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z04)
                .practitioner(target.getLicenseNumber(), target.getLicenseType())
                .forProvider(target.getProviderNo())
                .startTimestamp(windowStart)
                .endTimestamp(windowEnd)
                .maxQuantity(pageSize)
                .continuationPointer(continuationPointer)
                .build();
    }

    /** Leaves the date of the row alone: it tells since when the target could not be read. */
    private void markTargetFailed(Long targetId, String errorCategory) {
        String safeCategory = sanitizeErrorCategory(errorCategory);
        requiresNewTx.executeWithoutResult(status -> {
            OlisProviderPollState fresh = pollStateDao.findForUpdate(targetId);
            if (fresh != null) {
                fresh.setLastRunStatus("FAILED");
                fresh.setLastErrorCategory(safeCategory);
                pollStateDao.saveOrUpdate(fresh);
            }
        });
    }

    /** Decides whether OLIS could be reached. A run that asked for no target says nothing about that. */
    private void updateConnectionHealth(RunTotals totals, String actor) {
        int asked = totals.targetsPolled - totals.targetsWithoutStart;
        if (totals.leaseLost || (asked > 0 && totals.failedTargets.size() == asked)) {
            countFailedPoll(totals.lastErrorCategory, actor);
        } else if (asked > 0) {
            noteWorkingConnection(totals.failedTargets.isEmpty() ? null : totals.lastErrorCategory, actor);
            totals.failedTargets.forEach(failed -> alertIfItKeepsFailing(failed, actor));
        }
    }

    private void noteWorkingConnection(String categoryOfFailedTarget, String actor) {
        Instant now = clock.instant();
        requiresNewTx.executeWithoutResult(status -> configDao.findSingletonForUpdate().ifPresent(cfg -> {
            cfg.setConsecutiveFailureCount(0);
            cfg.setLastSuccessAt(now);
            if (categoryOfFailedTarget != null) {
                cfg.setLastFailureAt(now);
            }
            cfg.setLastFailureCategory(sanitizeErrorCategory(categoryOfFailedTarget));
            cfg.setLastUpdateUser(actor);
            cfg.setLastUpdateDate(now);
            configDao.saveOrUpdate(cfg);
        }));
    }

    /**
     * One target alone can fail for ever, for example because OLIS does not know its licence number. Only polls that
     * read others count: an outage has its own alert, and it may end in the middle of a poll.
     */
    private void alertIfItKeepsFailing(FailedTarget failed, String actor) {
        OlisProviderPollState target = failed.target();
        Instant lastRead = target.getLastUpdateDate();
        boolean often = Boolean.TRUE.equals(requiresNewTx.execute(status -> configDao.findSingleton()
                .map(cfg -> pollRunDao.countPartialPollsStartedAfter(lastRead) >= alertThreshold(cfg)).orElse(false)));
        if (often) {
            raiseOutageAlert(" of " + target.getLicenseType() + " " + target.getLicenseNumber(), lastRead,
                    failed.errorCategory(), actor);
        }
    }

    private void countFailedPoll(String errorCategory, String actor) {
        Instant now = clock.instant();
        String safeCategory = sanitizeErrorCategory(errorCategory);
        OlisConfig config = requiresNewTx.execute(status -> {
            OlisConfig cfg = configDao.findSingletonForUpdate().orElse(null);
            if (cfg == null) {
                return null;
            }
            cfg.setConsecutiveFailureCount(cfg.getConsecutiveFailureCount() + 1);
            cfg.setLastFailureAt(now);
            cfg.setLastFailureCategory(safeCategory);
            cfg.setLastUpdateUser(actor);
            cfg.setLastUpdateDate(now);
            configDao.saveOrUpdate(cfg);
            return cfg;
        });
        if (config != null && config.getConsecutiveFailureCount() >= alertThreshold(config)) {
            raiseOutageAlert("", config.getLastSuccessAt(), safeCategory, actor);
        }
    }

    private static int alertThreshold(OlisConfig config) {
        return Math.max(1, config.getOutageAlertThreshold());
    }

    /** The last success names the outage: every failed poll writes the same text, and one alert is enough. */
    private void raiseOutageAlert(String ofTarget, Instant lastSuccess, String category, String actor) {
        String words = OlisFailureCause.inWords(category);
        auditLogService.recordAlertOnce(
                mapAlertType(category),
                OlisAlertEvent.Severity.CRITICAL,
                (lastSuccess == null ? "OLIS polling" + ofTarget + " has never succeeded"
                                : "No OLIS poll" + ofTarget + " succeeded since "
                                        + lastSuccess.truncatedTo(ChronoUnit.SECONDS))
                        + " (category=" + (category != null ? category : "POLL_FAILURE")
                        + (words.isEmpty() ? "" : ": " + words) + ")",
                actor);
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
        if (targetsPolled == 0) {
            return OlisPollRun.RunStatus.DISABLED;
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
            OlisPollRun.RunStatus status, RunTotals totals) {
        if (totals.leaseLost) {
            return "Polling halted early because distributed lease renewal failed";
        }
        if (status == OlisPollRun.RunStatus.DISABLED) {
            return "No polling target is switched on, so OLIS was not asked";
        }
        if (status == OlisPollRun.RunStatus.SUCCESS) {
            return totals.reportsMissing == 0
                    ? null : totals.reportsMissing + " report(s) are missing from the inbox; see the alerts";
        }
        String safeCategory = sanitizeErrorCategory(totals.lastErrorCategory);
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
        if (ex instanceof OlisParseException unreadable && sanitizeErrorCategory(unreadable.getErrorCode()) != null) {
            return sanitizeErrorCategory(unreadable.getErrorCode());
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
        private int targetsWithoutStart;
        private int reportsReceived;
        private int reportsIngested;
        private int reportsDuplicate;
        private int reportsMissing;
        private boolean leaseLost;
        private String lastErrorCategory;
        /** Those that were asked for; a target without a start is not among them. */
        private final List<FailedTarget> failedTargets = new ArrayList<>();
    }

    private record FailedTarget(OlisProviderPollState target, String errorCategory) {
    }

    /** Another server has the lease now, so this run may not ask or store anything more. */
    private static final class LeaseLostException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    /** OLIS does not give the rest of an answer any more. */
    private static final class PointerRefusedException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        PointerRefusedException(OlisTransportException answer) {
            super(answer);
        }

        OlisTransportException answer() {
            return (OlisTransportException) getCause();
        }
    }
}
