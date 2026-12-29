/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.hrm.service;

import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmCredentialVaultException;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmCredentialVaultService;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmDecryptedCredentials;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmAlertEventDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollItemDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollLockDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollRunDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmSftpConfigDao;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmIngestionPipelineService;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmIngestionResult;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmAlertEvent;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmAlertEvent.AlertType;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmAlertEvent.Severity;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollItem;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollItem.Outcome;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollLock;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun.RunStatus;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun.TriggerType;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmRemoteFile;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmRemoteFilenameValidator;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpClient;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpClientFactory;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpConnectionSpec;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpException;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpException.Category;
import io.github.carlos_emr.carlos.integration.hrm.sftp.JschHrmSftpClient;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.apache.logging.log4j.Logger;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Cluster-safe OntarioMD HRM SFTP polling orchestrator coordinating Ontario-region and
 * enabled feature gates, distributed {@code hrm_poll_lock} leasing, isolated per-file
 * ingestion through {@link HrmIngestionPipelineService}, structured {@code hrm_poll_run} /
 * {@code hrm_poll_item} operational auditing, and outage / host-key mismatch alerting.
 *
 * @since 2026-12-20
 */
public class HrmSftpPollingOrchestrator {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String SYSTEM_AUDIT_USER = "SYSTEM";
    private static final Duration DEFAULT_LEASE_DURATION = Duration.ofMinutes(15);
    private static final int MAX_LEASE_TOKEN_LENGTH = 128;
    /** The same trouble with files, without and with other reports that arrive in the same poll. */
    private static final Set<String> FILES_FAILED = Set.of("INGESTION_FAILED", "PARTIAL_INGESTION_FAILURE");
    /** Deletions that the server refused before and that one poll tries again. */
    private static final int MAX_DELETE_RETRIES_PER_POLL = 50;
    /** Keeps a clinic full of users who wait for a report from asking the hospital server all the time. */
    private static final Duration MANUAL_POLL_GAP = Duration.ofMinutes(5);
    private static final String LEASE_HELD = "LEASE_HELD";
    private static final String INTERRUPTED = "INTERRUPTED";
    private static final String UNEXPECTED_ERROR = "UNEXPECTED_ERROR";

    private final HrmFeatureAvailability featureAvailability;
    private final HrmSftpConfigDao configDao;
    private final HrmPollLockDao pollLockDao;
    private final HrmPollRunDao pollRunDao;
    private final HrmPollItemDao pollItemDao;
    private final HrmAlertEventDao alertEventDao;
    private final HrmCredentialVaultService credentialVaultService;
    private final HrmIngestionPipelineService ingestionPipelineService;
    private final HrmSftpClientFactory sftpClientFactory;
    private final SecurityInfoManager securityInfoManager;
    private final PlatformTransactionManager transactionManager;
    private final Clock clock;
    private final String ownerNodeId;
    private final Duration leaseDuration;
    private final int maxFilesPerPoll;

    /**
     * Constructs the polling orchestrator with production defaults for node ID, lease TTL,
     * and per-poll file cap.
     *
     * @param featureAvailability      HrmFeatureAvailability Ontario deployment guard
     * @param configDao                HrmSftpConfigDao singleton config DAO
     * @param pollLockDao              HrmPollLockDao distributed lease lock DAO
     * @param pollRunDao               HrmPollRunDao poll run audit DAO
     * @param pollItemDao              HrmPollItemDao poll item audit DAO
     * @param alertEventDao            HrmAlertEventDao alert event DAO
     * @param credentialVaultService   HrmCredentialVaultService encrypted vault service
     * @param ingestionPipelineService HrmIngestionPipelineService atomic ingestion pipeline
     * @param sftpClientFactory        HrmSftpClientFactory factory creating fresh SFTP clients
     * @param securityInfoManager      SecurityInfoManager RBAC evaluator
     * @param transactionManager       PlatformTransactionManager Spring transaction manager
     * @param clock                    Clock UTC clock
     */
    public HrmSftpPollingOrchestrator(
            HrmFeatureAvailability featureAvailability,
            HrmSftpConfigDao configDao,
            HrmPollLockDao pollLockDao,
            HrmPollRunDao pollRunDao,
            HrmPollItemDao pollItemDao,
            HrmAlertEventDao alertEventDao,
            HrmCredentialVaultService credentialVaultService,
            HrmIngestionPipelineService ingestionPipelineService,
            HrmSftpClientFactory sftpClientFactory,
            SecurityInfoManager securityInfoManager,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this(
                featureAvailability,
                configDao,
                pollLockDao,
                pollRunDao,
                pollItemDao,
                alertEventDao,
                credentialVaultService,
                ingestionPipelineService,
                sftpClientFactory,
                securityInfoManager,
                transactionManager,
                clock,
                "node-" + UUID.randomUUID().toString().substring(0, 12),
                DEFAULT_LEASE_DURATION,
                JschHrmSftpClient.DEFAULT_MAX_FILES_PER_POLL);
    }

    /**
     * Constructs the polling orchestrator with explicit node ID, lease TTL, and file cap.
     *
     * @param featureAvailability      HrmFeatureAvailability Ontario deployment guard
     * @param configDao                HrmSftpConfigDao singleton config DAO
     * @param pollLockDao              HrmPollLockDao distributed lease lock DAO
     * @param pollRunDao               HrmPollRunDao poll run audit DAO
     * @param pollItemDao              HrmPollItemDao poll item audit DAO
     * @param alertEventDao            HrmAlertEventDao alert event DAO
     * @param credentialVaultService   HrmCredentialVaultService encrypted vault service
     * @param ingestionPipelineService HrmIngestionPipelineService atomic ingestion pipeline
     * @param sftpClientFactory        HrmSftpClientFactory factory creating fresh SFTP clients
     * @param securityInfoManager      SecurityInfoManager RBAC evaluator
     * @param transactionManager       PlatformTransactionManager Spring transaction manager
     * @param clock                    Clock UTC clock
     * @param ownerNodeId              String stable node identifier for lease ownership
     * @param leaseDuration            Duration positive distributed lease TTL
     * @param maxFilesPerPoll          int positive per-poll file count limit
     */
    public HrmSftpPollingOrchestrator(
            HrmFeatureAvailability featureAvailability,
            HrmSftpConfigDao configDao,
            HrmPollLockDao pollLockDao,
            HrmPollRunDao pollRunDao,
            HrmPollItemDao pollItemDao,
            HrmAlertEventDao alertEventDao,
            HrmCredentialVaultService credentialVaultService,
            HrmIngestionPipelineService ingestionPipelineService,
            HrmSftpClientFactory sftpClientFactory,
            SecurityInfoManager securityInfoManager,
            PlatformTransactionManager transactionManager,
            Clock clock,
            String ownerNodeId,
            Duration leaseDuration,
            int maxFilesPerPoll) {
        this.featureAvailability = Objects.requireNonNull(featureAvailability);
        this.configDao = Objects.requireNonNull(configDao);
        this.pollLockDao = Objects.requireNonNull(pollLockDao);
        this.pollRunDao = Objects.requireNonNull(pollRunDao);
        this.pollItemDao = Objects.requireNonNull(pollItemDao);
        this.alertEventDao = Objects.requireNonNull(alertEventDao);
        this.credentialVaultService = Objects.requireNonNull(credentialVaultService);
        this.ingestionPipelineService = Objects.requireNonNull(ingestionPipelineService);
        this.sftpClientFactory = Objects.requireNonNull(sftpClientFactory);
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager);
        this.transactionManager = Objects.requireNonNull(transactionManager);
        this.clock = Objects.requireNonNull(clock);
        this.ownerNodeId = Objects.requireNonNull(ownerNodeId);
        this.leaseDuration = leaseDuration == null || leaseDuration.isNegative() || leaseDuration.isZero()
                ? DEFAULT_LEASE_DURATION
                : leaseDuration;
        this.maxFilesPerPoll = maxFilesPerPoll > 0 ? maxFilesPerPoll : JschHrmSftpClient.DEFAULT_MAX_FILES_PER_POLL;
    }

    /**
     * Executes a scheduled HRM SFTP poll cycle. Returns immediately without querying any
     * HRM transport table when deployed outside Ontario ({@code billregion != ON}).
     *
     * @return HrmPollRun execution summary
     */
    public HrmPollRun runScheduledPoll() {
        return executePoll(TriggerType.SCHEDULED, null);
    }

    /**
     * Executes an operator-initiated manual HRM SFTP poll after enforcing
     * {@code _hrm.administrator} or {@code _admin.hrm} write privilege and recording a
     * structured {@link LogAction} audit entry.
     *
     * @param loggedInInfo LoggedInInfo authenticated administrator session
     * @return HrmPollRun execution summary
     * @throws SecurityException if the caller lacks required HRM administrator write privilege
     */
    public HrmPollRun triggerManualPoll(LoggedInInfo loggedInInfo) {
        requireHrmAdminWritePrivilege(loggedInInfo);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        LogAction.addLogSynchronous(loggedInInfo, "hrm.poll.manual", "trigger=MANUAL");
        return executePoll(TriggerType.MANUAL, providerNo);
    }

    /**
     * Fetches reports at once for a user who may read them and needs no administrative rights for it (HRM01.02).
     * Shortly after another fetch by hand nothing is asked of the server, and the result of that fetch is returned.
     *
     * @param loggedInInfo LoggedInInfo authenticated user session
     * @return HrmPollRun execution summary of this fetch, or of the one just before it
     * @throws SecurityException if the caller may not read hospital reports
     */
    public HrmPollRun fetchReports(LoggedInInfo loggedInInfo) {
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)) {
            throw new SecurityException("missing required sec object (_hrm)");
        }
        Optional<HrmPollRun> justBefore = findLastFetchWithinGap();
        if (justBefore.isPresent()) {
            return justBefore.get();
        }
        LogAction.addLogSynchronous(loggedInInfo, "hrm.poll.manual", "trigger=MANUAL");
        return executePoll(TriggerType.MANUAL, loggedInInfo.getLoggedInProviderNo());
    }

    /**
     * @return Optional containing the time from which {@link #fetchReports} asks the server again, or empty when it
     *         would do so now
     */
    public Optional<Instant> nextFetchAt() {
        return findLastFetchWithinGap().map(run -> run.getStartedAt().plus(MANUAL_POLL_GAP));
    }

    private Optional<HrmPollRun> findLastFetchWithinGap() {
        if (!featureAvailability.isOntarioDeployment()) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        return inNewReadOnlyTransaction(() -> pollRunDao.findLastManualBetween(now.minus(MANUAL_POLL_GAP), now));
    }

    /**
     * Polls at once and fetches again the files that polling skips because processing them failed before.
     * Files left over because of the per-poll limit, or because no poll could run now, follow in later polls.
     *
     * @param loggedInInfo LoggedInInfo authenticated administrator session
     * @return HrmPollRun execution summary
     * @throws SecurityException if the caller lacks required HRM administrator write privilege
     */
    public HrmPollRun retrySkippedFiles(LoggedInInfo loggedInInfo) {
        requireHrmAdminWritePrivilege(loggedInInfo);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        if (featureAvailability.isOntarioDeployment()) {
            int released = releaseSkippedFiles(providerNo);
            LogAction.addLogSynchronous(loggedInInfo, "hrm.poll.retry", "skippedFiles=" + released);
        }
        return executePoll(TriggerType.MANUAL, providerNo);
    }

    private int releaseSkippedFiles(String auditUser) {
        return inNewTransaction(() -> Integer.valueOf(
                pollItemDao.releaseQuarantinedFiles(auditUser, clock.instant()))).intValue();
    }

    /**
     * Acknowledges an active HRM operational alert after enforcing HRM administrator write privilege.
     *
     * @param loggedInInfo LoggedInInfo authenticated administrator session
     * @param alertId      Long alert event ID
     * @return boolean {@code true} if the alert existed and was acknowledged
     * @throws SecurityException if the caller lacks required HRM administrator write privilege
     */
    public boolean acknowledgeAlert(LoggedInInfo loggedInInfo, Long alertId) {
        requireHrmAdminWritePrivilege(loggedInInfo);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        Instant now = clock.instant();
        Boolean acknowledged = inNewTransaction(() -> Boolean.valueOf(alertEventDao.acknowledge(alertId, providerNo, now)));
        if (Boolean.TRUE.equals(acknowledged)) {
            LogAction.addLogSynchronous(loggedInInfo, "hrm.alert.ack", "alertId=" + alertId);
        }
        return Boolean.TRUE.equals(acknowledged);
    }

    /**
     * Returns whether the current deployment is Ontario and has HRM SFTP polling enabled,
     * along with the configured poll interval in minutes (or {@code -1} when inactive).
     *
     * @return int configured poll interval in minutes, or {@code -1} when disabled / non-Ontario
     */
    public int getActivePollIntervalMinutes() {
        if (!featureAvailability.isOntarioDeployment()) {
            return -1;
        }
        return inNewReadOnlyTransaction(() -> configDao.findSingleton()
                .filter(HrmSftpConfig::isEnabled)
                .map(HrmSftpConfig::getPollIntervalMinutes)
                .orElse(Integer.valueOf(-1)))
                .intValue();
    }

    private HrmPollRun executePoll(TriggerType triggerType, String triggeredByProvider) {
        Instant startedAt = clock.instant();
        String auditUser = triggeredByProvider != null && !triggeredByProvider.isBlank()
                ? triggeredByProvider.trim()
                : SYSTEM_AUDIT_USER;

        // 1. Fail-closed Ontario region guard: NEVER query hrm_* tables on BC / generic deployments.
        if (!featureAvailability.isOntarioDeployment()) {
            return buildUnsavedRun(triggerType, triggeredByProvider, startedAt, RunStatus.DISABLED,
                    "NON_ONTARIO_DEPLOYMENT", "HRM SFTP transport is restricted to Ontario deployments");
        }

        // 2. Check singleton enabled flag.
        HrmSftpConfig config = inNewReadOnlyTransaction(() -> configDao.findSingleton().orElse(null));
        if (config == null || !config.isEnabled()) {
            if (triggerType == TriggerType.MANUAL) {
                return persistTerminalRun(triggerType, triggeredByProvider, startedAt, RunStatus.DISABLED,
                        "HRM_SFTP_DISABLED", "HRM SFTP polling is currently disabled", auditUser);
            }
            return buildUnsavedRun(triggerType, triggeredByProvider, startedAt, RunStatus.DISABLED,
                    "HRM_SFTP_DISABLED", "HRM SFTP polling is currently disabled");
        }

        // 3. Acquire cluster-safe distributed lease lock with a unique per-run token so
        // concurrent scheduled and manual polls on the same node cannot overlap.
        String leaseToken = buildLeaseToken(ownerNodeId);
        boolean leaseAcquired = Boolean.TRUE.equals(inNewTransaction(() -> Boolean.valueOf(
                pollLockDao.tryAcquireLease(
                        HrmPollLock.DEFAULT_LOCK_NAME, leaseToken, leaseDuration, auditUser))));
        if (!leaseAcquired) {
            HrmPollRun skipped = persistTerminalRun(triggerType, triggeredByProvider, startedAt,
                    RunStatus.SKIPPED_LOCKED,
                    LEASE_HELD, "Another HRM SFTP poll currently holds the distributed poll lease", auditUser);
            if (triggerType == TriggerType.SCHEDULED) {
                countSkippedPoll(skipped.getId(), startedAt, auditUser);
            }
            return skipped;
        }

        HrmPollRun run = null;
        try {
            run = inNewTransaction(() -> {
                closeUnfinishedRuns(startedAt, auditUser);
                HrmPollRun r = new HrmPollRun();
                r.setTriggerType(triggerType.name());
                r.setTriggeredByProvider(triggeredByProvider);
                r.setStartedAt(startedAt);
                r.setStatus(RunStatus.RUNNING.name());
                r.setLastUpdateUser(auditUser);
                r.setLastUpdateDate(startedAt);
                pollRunDao.persist(r);
                pollRunDao.flush();
                return r;
            });
            return runUnderLease(run, leaseToken, auditUser);
        } finally {
            Instant releaseTime = clock.instant();
            try {
                inNewTransaction(() -> Boolean.valueOf(
                        pollLockDao.releaseLease(HrmPollLock.DEFAULT_LOCK_NAME, leaseToken, releaseTime, auditUser)));
            } catch (RuntimeException releaseEx) {
                logger.warn("Unable to release HRM SFTP poll lease for run={}; lease will expire automatically",
                        run != null ? run.getId() : null);
            }
        }
    }

    static String buildLeaseToken(String nodeId) {
        String suffix = ":" + UUID.randomUUID();
        int maxPrefixLen = Math.max(1, MAX_LEASE_TOKEN_LENGTH - suffix.length());
        String prefix = nodeId.length() <= maxPrefixLen ? nodeId : nodeId.substring(0, maxPrefixLen);
        return prefix + suffix;
    }

    private HrmPollRun runUnderLease(HrmPollRun run, String leaseToken, String auditUser) {
        int discovered = 0;
        int ingested = 0;
        int duplicate = 0;
        int failed = 0;
        int transientFailed = 0;
        boolean ackFailureOccurred = false;
        boolean leaseLost = false;

        try (HrmDecryptedCredentials creds = credentialVaultService.loadDecryptedCredentials();
             HrmSftpClient sftpClient = sftpClientFactory.create()) {
            byte[] privateKeyCopy = creds.copySshPrivateKeyBytes();
            byte[] passphraseCopy = creds.copySshPassphraseBytes();
            HrmSftpConnectionSpec spec;
            try {
                spec = new HrmSftpConnectionSpec(
                        creds.getSftpHost(),
                        creds.getSftpPort(),
                        creds.getSftpUsername(),
                        creds.getKnownHostsEntry(),
                        creds.getHostKeyFingerprint(),
                        privateKeyCopy,
                        passphraseCopy,
                        HrmSftpConnectionSpec.DEFAULT_CONNECT_TIMEOUT_MS,
                        HrmSftpConnectionSpec.DEFAULT_SOCKET_TIMEOUT_MS);
            } finally {
                if (privateKeyCopy != null) {
                    Arrays.fill(privateKeyCopy, (byte) 0);
                }
                if (passphraseCopy != null) {
                    Arrays.fill(passphraseCopy, (byte) 0);
                }
            }

            EarlierResults earlier = loadEarlierResults(creds.isDeleteRemoteAfterCommit());
            List<HrmRemoteFile> remoteFiles;
            try {
                sftpClient.connect(spec);
                remoteFiles = listFilesToFetch(sftpClient, creds.getRemoteDirectory(), earlier);
            } catch (HrmSftpException sftpEx) {
                boolean hostKeyMismatch = sftpEx.getCategory() == Category.HOST_KEY_MISMATCH;
                return recordPollConnectionFailure(
                        run,
                        sftpEx.getCategory().name(),
                        hostKeyMismatch
                                ? "HRM SFTP server host key failed strict pin verification"
                                : "HRM SFTP connection or inbox listing failed",
                        hostKeyMismatch,
                        auditUser);
            } finally {
                spec.clearSecrets();
            }

            discovered = remoteFiles.size();

            // Process every discovered file independently: renew the distributed lease across
            // long batches and stop immediately if ownership is lost to prevent overlap.
            for (HrmRemoteFile remoteFile : remoteFiles) {
                if (!renewLease(leaseToken, auditUser)) {
                    leaseLost = true;
                    logger.warn("Lost HRM SFTP poll lease mid-batch for run={}; halting remaining files", run.getId());
                    break;
                }

                HrmIngestionResult itemResult;
                try {
                    itemResult = ingestionPipelineService.ingestRemoteFile(
                            sftpClient,
                            creds.getRemoteDirectory(),
                            remoteFile,
                            creds.getAesDecryptionKeyHex(),
                            creds.getMaxFileSizeBytes(),
                            creds.isDeleteRemoteAfterCommit(),
                            run.getId());
                } catch (RuntimeException | Error unexpected) {
                    // On record, so that the next poll takes the files behind this one first.
                    try {
                        recordPollItemAndAlerts(run.getId(), remoteFile, new HrmIngestionResult(
                                Outcome.PERSIST_FAILED, null, null,
                                HrmRemoteFilenameValidator.sha256Hex(remoteFile.filename()), null, false,
                                UNEXPECTED_ERROR), auditUser);
                    } catch (RuntimeException notRecorded) {
                        unexpected.addSuppressed(notRecorded);
                    }
                    throw unexpected;
                }

                recordPollItemAndAlerts(run.getId(), remoteFile, itemResult, auditUser);

                switch (itemResult.outcome()) {
                    case INGESTED:
                        ingested++;
                        break;
                    case DUPLICATE_EXACT:
                    case ROUTED_EXISTING:
                        duplicate++;
                        break;
                    case COMMITTED_ACK_FAILED:
                        ackFailureOccurred = true;
                        if (itemResult.committedOutcome() == Outcome.DUPLICATE_EXACT
                                || itemResult.committedOutcome() == Outcome.ROUTED_EXISTING) {
                            duplicate++;
                        } else {
                            ingested++;
                        }
                        break;
                    case DECRYPT_FAILED:
                    case SCHEMA_INVALID:
                        failed++;
                        break;
                    case STORAGE_FAILED:
                    case PERSIST_FAILED:
                    default:
                        failed++;
                        if (!isTerminalPoisonErrorCode(itemResult.errorCode())) {
                            transientFailed++;
                        }
                        break;
                }
            }

            if (failed > 0) {
                releaseFilesRefusedUnderFormerSettings(creds, auditUser);
            }
            if (!leaseLost && creds.isDeleteRemoteAfterCommit() && earlier.hasUndeletedFiles()) {
                DeleteOutcome deleteOutcome = deleteStoredFiles(
                        sftpClient, creds.getRemoteDirectory(), earlier, run.getId(), leaseToken, auditUser);
                if (deleteOutcome == DeleteOutcome.LEASE_LOST) {
                    leaseLost = true;
                } else if (deleteOutcome == DeleteOutcome.DELETE_FAILED) {
                    ackFailureOccurred = true;
                }
            }
            if (leaseLost) {
                return finalizeCompletedRun(
                        run, discovered, ingested, duplicate, failed + 1, transientFailed + 1,
                        true, true, auditUser);
            }
            return finalizeCompletedRun(
                    run, discovered, ingested, duplicate, failed, transientFailed,
                    ackFailureOccurred, false, auditUser);
        } catch (HrmCredentialVaultException e) {
            return recordPollConnectionFailure(
                    run, "VAULT_ERROR", "HRM credential vault failed to load active transport credentials",
                    false, auditUser);
        } catch (RuntimeException | Error unexpected) {
            logger.warn("Unexpected error during HRM poll run={}", run.getId());
            HrmPollRun closed = discovered > 0 || ingested > 0 || duplicate > 0 || failed > 0
                    ? finalizeCompletedRun(
                            run, discovered, ingested, duplicate, failed + 1, transientFailed + 1,
                            ackFailureOccurred, false, auditUser)
                    : recordPollConnectionFailure(
                            run, UNEXPECTED_ERROR, "HRM poll cycle encountered an unexpected internal error",
                            false, auditUser);
            if (unexpected instanceof Error error) {
                throw error;
            }
            return closed;
        }
    }

    /**
     * This poll holds the lease, so a run that is still marked as running is not at work: its server stopped in the
     * middle of it. Runs from before the last success say nothing about polling now and are only closed; comparison
     * uses the monotonic run ID rather than wall-clock {@code startedAt} so clock steps cannot hide or miscount runs.
     */
    private void closeUnfinishedRuns(Instant now, String auditUser) {
        List<HrmPollRun> unfinished = pollRunDao.findByStatus(RunStatus.RUNNING);
        if (unfinished.isEmpty()) {
            return;
        }
        HrmSftpConfig cfg = configDao.findSingletonForUpdate().orElse(null);
        long lastSuccessRunId = cfg != null ? pollRunDao.findLastWithoutFailure() : 0L;
        int failures = 0;
        for (HrmPollRun run : unfinished) {
            run.setCompletedAt(now);
            run.setStatus(RunStatus.FAILED.name());
            run.setErrorCategory(INTERRUPTED);
            run.setErrorSummary("HRM poll did not finish because the server stopped or lost the poll lease");
            run.setLastUpdateUser(auditUser);
            run.setLastUpdateDate(now);
            pollRunDao.merge(run);
            if (cfg != null && (lastSuccessRunId == 0L
                    || (run.getId() != null && run.getId() > lastSuccessRunId))) {
                failures = countFailedPoll(cfg, INTERRUPTED, now, auditUser);
            }
        }
        if (failures > 0 && failures >= cfg.getOutageAlertThreshold()) {
            raiseOutageAlert(cfg, unfinished.getLast().getId(), failures, INTERRUPTED, now, auditUser);
        }
    }

    /**
     * Saving a new key or a higher maximum size released only the failures known by then, not those of a run that
     * was still working with the settings from before.
     */
    private void releaseFilesRefusedUnderFormerSettings(HrmDecryptedCredentials used, String auditUser) {
        try (HrmDecryptedCredentials current = credentialVaultService.loadDecryptedCredentials()) {
            if (!used.getAesDecryptionKeyHex().equals(current.getAesDecryptionKeyHex())) {
                releaseSkippedFiles(auditUser);
            } else if (current.getMaxFileSizeBytes() > used.getMaxFileSizeBytes()) {
                inNewTransaction(() -> Integer.valueOf(
                        pollItemDao.releaseFilesRefusedForSize(auditUser, clock.instant())));
            }
        } catch (HrmCredentialVaultException e) {
            logger.debug("HRM settings are no longer complete; skipped files stay skipped");
        }
    }

    /** What to tell about a file that CARLOS will not fetch as it is, or {@code null} for any other outcome. */
    private static String refusalNotice(String errorCode) {
        return switch (errorCode == null ? "" : errorCode) {
            case "FILE_TOO_LARGE", "PAYLOAD_TOO_LARGE" ->
                    "An HRM report was not received because it is larger than the maximum file size. It stays on the"
                            + " server. Raise the maximum file size, or ask for the report to be sent another way";
            case "INVALID_FILENAME" ->
                    "An HRM report was not received because CARLOS cannot use its file name. It stays on the server."
                            + " Ask for the report to be sent again under another name";
            default -> null;
        };
    }

    private static boolean isTerminalPoisonErrorCode(String errorCode) {
        return "FILE_TOO_LARGE".equals(errorCode) || "INVALID_FILENAME".equals(errorCode);
    }

    /** What earlier polls did with the files that are still on the server, each by the SHA-256 of its name. */
    private record EarlierResults(Map<String, HrmPollItem> needNoDownload, Map<String, HrmPollItem> last) {

        /** Whether the server lists the file as it was when an earlier poll dealt with it. */
        boolean isKnown(HrmRemoteFile file) {
            return isUnchanged(lastResultOf(file), file);
        }

        HrmPollItem lastResultOf(HrmRemoteFile file) {
            return last.get(HrmRemoteFilenameValidator.sha256Hex(file.filename()));
        }

        boolean needsNoDownload(HrmRemoteFile file) {
            return isUnchanged(needNoDownload.get(HrmRemoteFilenameValidator.sha256Hex(file.filename())), file)
                    || isStoredButNotDeleted(file);
        }

        boolean hasUndeletedFiles() {
            return last.values().stream().anyMatch(EarlierResults::isUndeleted);
        }

        /**
         * The report in this very file is stored, so that the file may be deleted without reading it again. Size and
         * time have to be on record: another report can arrive under the same name.
         */
        boolean isStoredButNotDeleted(HrmRemoteFile file) {
            HrmPollItem result = lastResultOf(file);
            return result != null && isUndeleted(result)
                    && result.getRemoteSizeBytes() != null && result.getRemoteModifiedEpochSeconds() != null
                    && isUnchanged(result, file);
        }

        private static boolean isUndeleted(HrmPollItem result) {
            return Outcome.COMMITTED_ACK_FAILED.name().equals(result.getOutcome());
        }
    }

    private EarlierResults loadEarlierResults(boolean deleteRemoteAfterCommit) {
        return inNewReadOnlyTransaction(() -> {
            List<HrmPollItem> needNoDownload = new ArrayList<>(pollItemDao.findQuarantinedFiles());
            if (!deleteRemoteAfterCommit) {
                needNoDownload.addAll(pollItemDao.findRetainedProcessedFiles());
            }
            return new EarlierResults(
                    lastByFile(needNoDownload), lastByFile(pollItemDao.findLastResultsOfFilesLeftOnServer()));
        });
    }

    private static Map<String, HrmPollItem> lastByFile(List<HrmPollItem> items) {
        Map<String, HrmPollItem> latest = new HashMap<>();
        for (HrmPollItem item : items) {
            latest.merge(item.getRemoteFilenameSha256(), item, (a, b) -> a.getId() > b.getId() ? a : b);
        }
        return latest;
    }

    /**
     * New files come first: files that fail at every poll must not take the places of reports nobody has seen. The
     * others follow in turn, those left alone for longest first, because a poll can end at one of them. A release
     * counts as the failure it ends.
     */
    private List<HrmRemoteFile> listFilesToFetch(HrmSftpClient sftpClient, String directory, EarlierResults earlier)
            throws HrmSftpException {
        if (earlier.last().isEmpty() && earlier.needNoDownload().isEmpty()) {
            return sftpClient.listFiles(directory, maxFilesPerPoll);
        }
        Comparator<HrmRemoteFile> byLastTry = Comparator.comparing(
                file -> earlier.isKnown(file) ? earlier.lastResultOf(file) : null,
                Comparator.nullsFirst(Comparator.comparing(HrmPollItem::getPollRunId)
                        .thenComparing(HrmPollItem::getId)));
        return sftpClient.listFiles(directory, Integer.MAX_VALUE, earlier::needsNoDownload).stream()
                .sorted(byLastTry).limit(maxFilesPerPoll).toList();
    }

    private enum DeleteOutcome {
        ALL_DELETED,
        DELETE_FAILED,
        LEASE_LOST
    }

    /**
     * Tries again to delete files whose report is stored, those left alone for longest first. The directory is
     * listed anew, because fetching the other files takes a while in which a hospital may replace one.
     *
     * @return DeleteOutcome whether all requested files were deleted, a delete/listing failed, or the lease was lost
     */
    private DeleteOutcome deleteStoredFiles(
            HrmSftpClient sftpClient, String directory, EarlierResults earlier,
            Long pollRunId, String leaseToken, String auditUser) {
        List<HrmRemoteFile> files;
        try {
            files = sftpClient.listFiles(directory, Integer.MAX_VALUE, file -> !earlier.isStoredButNotDeleted(file));
        } catch (HrmSftpException e) {
            logger.warn("HRM poll run={} could not list the files left to delete, category={}",
                    pollRunId, e.getCategory());
            return DeleteOutcome.DELETE_FAILED;
        }
        List<HrmRemoteFile> oldestTryFirst = files.stream()
                .sorted(Comparator.comparing(file -> earlier.lastResultOf(file).getId()))
                .limit(MAX_DELETE_RETRIES_PER_POLL).toList();
        boolean allDeleted = true;
        for (HrmRemoteFile file : oldestTryFirst) {
            if (!renewLease(leaseToken, auditUser)) {
                return DeleteOutcome.LEASE_LOST;
            }
            HrmPollItem stored = earlier.lastResultOf(file);
            boolean deleted = false;
            try {
                sftpClient.deleteFile(directory, file.filename());
                deleted = true;
            } catch (HrmSftpException e) {
                if (e.getCategory() != Category.DELETE_FAILED) {
                    return DeleteOutcome.DELETE_FAILED;
                }
                allDeleted = false;
            }
            recordPollItemAndAlerts(pollRunId, file, new HrmIngestionResult(
                    deleted ? Outcome.DUPLICATE_EXACT : Outcome.COMMITTED_ACK_FAILED, null,
                    stored.getHrmDocumentId(), stored.getRemoteFilenameSha256(), stored.getPayloadSha256(),
                    deleted, deleted ? null : stored.getErrorCode()), auditUser);
        }
        return allDeleted ? DeleteOutcome.ALL_DELETED : DeleteOutcome.DELETE_FAILED;
    }

    private boolean renewLease(String leaseToken, String auditUser) {
        return Boolean.TRUE.equals(inNewTransaction(() -> Boolean.valueOf(
                pollLockDao.renewLease(HrmPollLock.DEFAULT_LOCK_NAME, leaseToken, leaseDuration, auditUser))));
    }

    /** A hospital may replace a file under the same name. Older rows have only the name to go by. */
    private static boolean isUnchanged(HrmPollItem seen, HrmRemoteFile file) {
        return seen != null
                && (seen.getRemoteSizeBytes() == null || seen.getRemoteSizeBytes() == file.sizeBytes())
                && (seen.getRemoteModifiedEpochSeconds() == null
                        || seen.getRemoteModifiedEpochSeconds() == file.modifiedEpochSeconds());
    }

    private void recordPollItemAndAlerts(
            Long pollRunId, HrmRemoteFile remoteFile, HrmIngestionResult itemResult, String auditUser) {
        Instant now = clock.instant();
        inNewTransaction(() -> {
            HrmPollItem item = new HrmPollItem();
            item.setPollRunId(pollRunId);
            item.setRemoteFilenameSha256(itemResult.remoteFilenameSha256());
            item.setRemoteSizeBytes(remoteFile.sizeBytes());
            item.setRemoteModifiedEpochSeconds(remoteFile.modifiedEpochSeconds());
            item.setPayloadSha256(itemResult.payloadSha256());
            item.setOutcome(itemResult.outcome().name());
            item.setHrmDocumentId(itemResult.hrmDocumentId());
            item.setRemoteDeleted(itemResult.remoteDeleted());
            item.setErrorCode(itemResult.errorCode());
            item.setProcessedAt(now);
            item.setLastUpdateUser(auditUser);
            item.setLastUpdateDate(now);
            pollItemDao.persist(item);

            String refusal = refusalNotice(itemResult.errorCode());
            if (refusal != null) {
                persistAlert(AlertType.FILE_REFUSED, Severity.WARNING, pollRunId, refusal, auditUser, now);
                return null;
            }
            switch (itemResult.outcome()) {
                case DECRYPT_FAILED:
                    persistAlert(AlertType.DECRYPT_FAILURE, Severity.WARNING, pollRunId,
                            "HRM report failed AES decryption; remote file quarantined for operator review",
                            auditUser, now);
                    break;
                case SCHEMA_INVALID:
                    persistAlert(AlertType.SCHEMA_FAILURE, Severity.WARNING, pollRunId,
                            "HRM report failed OntarioMD HRM 1.1.2 schema validation; remote file quarantined",
                            auditUser, now);
                    break;
                case COMMITTED_ACK_FAILED:
                    // One notice for the refusal, and none for a file whose deletion is only tried again.
                    if (itemResult.committedOutcome() != null
                            && !alertEventDao.hasUnacknowledged(AlertType.ACK_FAILURE)) {
                        persistAlert(AlertType.ACK_FAILURE, Severity.WARNING, pollRunId,
                                "The HRM server did not let CARLOS delete a report that is stored. CARLOS tries again"
                                        + " at later polls. Later refusals are not listed until this notice is"
                                        + " acknowledged",
                                auditUser, now);
                    }
                    break;
                default:
                    break;
            }
            // One notice at a time: a hospital that never sends UTF-8 would push the failures off the page.
            if (itemResult.convertedFrom() != null
                    && itemResult.committedOutcome() == Outcome.INGESTED
                    && !alertEventDao.hasUnacknowledged(AlertType.ENCODING_CONVERTED)) {
                persistAlert(AlertType.ENCODING_CONVERTED, Severity.INFO, pollRunId,
                        "An HRM report was not sent in UTF-8; CARLOS converted it from " + itemResult.convertedFrom()
                                + ". Check accents and symbols in new reports. Later conversions are not listed"
                                + " until this notice is acknowledged",
                        auditUser, now);
            }
            return null;
        });
    }

    private HrmPollRun finalizeCompletedRun(
            HrmPollRun run,
            int discovered,
            int ingested,
            int duplicate,
            int failed,
            int transientFailed,
            boolean ackFailureOccurred,
            boolean leaseLost,
            String auditUser) {
        Instant completedAt = clock.instant();
        RunStatus finalStatus;
        String errorCategory = null;
        String errorSummary = null;
        if (leaseLost) {
            finalStatus = RunStatus.PARTIAL;
            errorCategory = "LEASE_LOST";
            errorSummary = "Distributed HRM SFTP poll lease was lost mid-batch";
        } else if (failed == 0 && !ackFailureOccurred) {
            finalStatus = RunStatus.SUCCESS;
        } else if (failed > 0 && ingested == 0 && duplicate == 0) {
            finalStatus = RunStatus.FAILED;
            errorCategory = "INGESTION_FAILED";
            errorSummary = "All discovered HRM files failed ingestion in this poll cycle";
        } else {
            finalStatus = RunStatus.PARTIAL;
            errorCategory = failed > 0 ? "PARTIAL_INGESTION_FAILURE" : "ACK_DELETE_FAILED";
            errorSummary = failed > 0
                    ? "One or more HRM files failed ingestion while other files succeeded"
                    : "Committed HRM reports succeeded locally with one or more remote rm failures";
        }

        final String finalErrorCategory = errorCategory;
        final String finalErrorSummary = errorSummary;
        return inNewTransaction(() -> {
            HrmPollRun managedRun = pollRunDao.findById(run.getId()).orElse(run);
            managedRun.setCompletedAt(completedAt);
            managedRun.setStatus(finalStatus.name());
            managedRun.setFilesDiscovered(discovered);
            managedRun.setFilesIngested(ingested);
            managedRun.setFilesDuplicate(duplicate);
            managedRun.setFilesFailed(failed);
            managedRun.setErrorCategory(finalErrorCategory);
            managedRun.setErrorSummary(finalErrorSummary);
            managedRun.setLastUpdateUser(auditUser);
            managedRun.setLastUpdateDate(completedAt);
            pollRunDao.merge(managedRun);

            HrmSftpConfig cfg = configDao.findSingletonForUpdate().orElse(null);
            if (cfg != null) {
                // A run in which every file failed is no success, even when each failure is blamed on its
                // file: that is also what a wrong decryption key looks like.
                if (transientFailed == 0 && !leaseLost && finalStatus != RunStatus.FAILED) {
                    cfg.setConsecutiveFailureCount(0);
                    cfg.setLastSuccessAt(completedAt);
                    cfg.setLastFailureCategory(null);
                } else {
                    int failures = countFailedPoll(cfg, finalErrorCategory, completedAt, auditUser);
                    if (isAlertDue(managedRun, failures, cfg.getOutageAlertThreshold())) {
                        raiseOutageAlert(
                                cfg, managedRun.getId(), failures, finalErrorCategory, completedAt, auditUser);
                    }
                }
                cfg.setLastUpdateUser(auditUser);
                cfg.setLastUpdateDate(completedAt);
                configDao.saveOrUpdate(cfg);
            }
            return managedRun;
        });
    }

    private HrmPollRun recordPollConnectionFailure(
            HrmPollRun run,
            String errorCategory,
            String errorSummary,
            boolean hostKeyMismatch,
            String auditUser) {
        Instant completedAt = clock.instant();
        return inNewTransaction(() -> {
            HrmPollRun managedRun = pollRunDao.findById(run.getId()).orElse(run);
            managedRun.setCompletedAt(completedAt);
            managedRun.setStatus(RunStatus.FAILED.name());
            managedRun.setErrorCategory(errorCategory);
            managedRun.setErrorSummary(errorSummary);
            managedRun.setLastUpdateUser(auditUser);
            managedRun.setLastUpdateDate(completedAt);
            pollRunDao.merge(managedRun);

            HrmSftpConfig cfg = configDao.findSingletonForUpdate().orElse(null);
            int failures = 1;
            int threshold = HrmSftpConfig.DEFAULT_OUTAGE_ALERT_THRESHOLD;
            if (cfg != null) {
                threshold = cfg.getOutageAlertThreshold();
                failures = countFailedPoll(cfg, errorCategory, completedAt, auditUser);
            }

            if (hostKeyMismatch) {
                keepOneAlert(
                        AlertType.HOST_KEY_MISMATCH,
                        cfg,
                        managedRun.getId(),
                        "HRM SFTP server SSH host key failed pinned verification; polling halted fail-closed",
                        auditUser,
                        completedAt);
            }
            if (isAlertDue(managedRun, failures, threshold)) {
                raiseOutageAlert(cfg, managedRun.getId(), failures, errorCategory, completedAt, auditUser);
            }
            return managedRun;
        });
    }

    /**
     * One skipped poll is normal, since a poll started by hand may still be running. Several in a row mean that no
     * new report has been asked for in all that time.
     */
    private void countSkippedPoll(Long pollRunId, Instant now, String auditUser) {
        inNewTransaction(() -> {
            HrmSftpConfig cfg = configDao.findSingletonForUpdate().orElse(null);
            if (cfg != null) {
                int failures = countFailedPoll(cfg, LEASE_HELD, now, auditUser);
                if (failures >= Math.max(2, cfg.getOutageAlertThreshold())) {
                    raiseOutageAlert(cfg, pollRunId, failures, LEASE_HELD, now, auditUser);
                }
            }
            return null;
        });
    }

    private static boolean isAlertDue(HrmPollRun run, int failures, int threshold) {
        return failures >= failuresToTell(run, threshold);
    }

    /** @return int number of polls in a row without a success, this one included; other reports may have arrived */
    private int countFailedPoll(HrmSftpConfig cfg, String errorCategory, Instant now, String auditUser) {
        int failures = cfg.getConsecutiveFailureCount() + 1;
        cfg.setConsecutiveFailureCount(failures);
        cfg.setLastFailureAt(now);
        cfg.setLastFailureCategory(errorCategory);
        cfg.setLastUpdateUser(auditUser);
        cfg.setLastUpdateDate(now);
        configDao.saveOrUpdate(cfg);
        return failures;
    }

    private void raiseOutageAlert(
            HrmSftpConfig cfg, Long pollRunId, int failures, String errorCategory, Instant now, String auditUser) {
        keepOneAlert(
                AlertType.SFTP_OUTAGE,
                cfg,
                pollRunId,
                "HRM SFTP polling failed " + (failures > 1 ? failures + " consecutive times " : "")
                        + "(category=" + errorCategory + ")",
                auditUser,
                now);
    }

    /**
     * An alert for each failed poll would bury the alerts about single reports, so one alert follows the outage. An
     * administrator who has acknowledged it wants to hear no more of that outage.
     */
    private void keepOneAlert(
            AlertType type, HrmSftpConfig cfg, Long pollRunId, String message, String auditUser, Instant now) {
        HrmAlertEvent last = alertEventDao.findLastForUpdate(type).orElse(null);
        if (last == null || (last.getAcknowledgedAt() != null && isNewTrouble(type, cfg, pollRunId))) {
            persistAlert(type, Severity.CRITICAL, pollRunId, message, auditUser, now);
        } else if (last.getAcknowledgedAt() == null) {
            Instant lastSuccess = cfg == null ? null : cfg.getLastSuccessAt();
            if (lastSuccess != null && !last.getCreatedAt().isAfter(lastSuccess)) {
                last.setCreatedAt(now);
            }
            last.setPollRunId(pollRunId);
            last.setMessage(message);
            last.setLastUpdateUser(auditUser);
            last.setLastUpdateDate(now);
            alertEventDao.merge(last);
        }
    }

    /**
     * Whether the acknowledged alerts do not cover what is wrong now. It takes more than a look at the last success:
     * a single file that can never be stored keeps polls from succeeding while all other reports arrive, and must not
     * hide that the server is down or that nothing is stored any more. Goes by the order of the runs, because the
     * clock may have been wrong at any of them.
     */
    private boolean isNewTrouble(AlertType type, HrmSftpConfig cfg, Long pollRunId) {
        HrmPollRun run = pollRunDao.findById(pollRunId).orElse(null);
        if (run == null || run.getErrorCategory() == null) {
            return true;
        }
        int failuresToTell = type == AlertType.HOST_KEY_MISMATCH ? 1 : failuresToTell(
                run, cfg == null ? HrmSftpConfig.DEFAULT_OUTAGE_ALERT_THRESHOLD : cfg.getOutageAlertThreshold());
        boolean filesFailed = FILES_FAILED.contains(run.getErrorCategory());
        long lastGood = run.getFilesDiscovered() > 0
                ? pollRunDao.findLastWithoutFailure()
                : pollRunDao.findLastThatReachedServer();
        long told = alertEventDao.findLastRunTold(
                type, filesFailed ? FILES_FAILED : Set.of(run.getErrorCategory()));
        if (told <= lastGood) {
            return pollRunDao.countFailuresAfter(lastGood) >= failuresToTell;
        }
        if (!filesFailed) {
            return false;
        }
        // Further files may have failed between the last stored report and the acknowledged alert. Nothing is stored
        // any more then, and each report that fails after it is part of the same outage.
        long lastStored = pollRunDao.findLastWithReports();
        if (pollItemDao.countRunsWithNewFailure(lastStored, told, lastStored) > 0) {
            return false;
        }
        // One file that keeps failing while others are stored, or nothing stored in several polls: each of these may
        // have ended at another file.
        return pollItemDao.hasFileFailingSince(pollRunId, told, failuresToTell)
                || pollItemDao.countRunsWithNewFailure(Math.max(told, lastStored), pollRunId, told) >= failuresToTell;
    }

    /** Somebody waits for the reports of a poll started by hand, so its failure is told at once (HRM03.02). */
    private static int failuresToTell(HrmPollRun run, int threshold) {
        return TriggerType.MANUAL.name().equals(run.getTriggerType()) ? 1 : threshold;
    }

    private void persistAlert(
            AlertType type,
            Severity severity,
            Long pollRunId,
            String message,
            String auditUser,
            Instant now) {
        HrmAlertEvent alert = new HrmAlertEvent();
        alert.setAlertType(type.name());
        alert.setSeverity(severity.name());
        alert.setPollRunId(pollRunId);
        alert.setMessage(message.length() <= 255 ? message : message.substring(0, 255));
        alert.setCreatedAt(now);
        alert.setLastUpdateUser(auditUser);
        alert.setLastUpdateDate(now);
        alertEventDao.persist(alert);
    }

    private HrmPollRun persistTerminalRun(
            TriggerType triggerType,
            String triggeredByProvider,
            Instant now,
            RunStatus status,
            String errorCategory,
            String errorSummary,
            String auditUser) {
        return inNewTransaction(() -> {
            HrmPollRun run = buildUnsavedRun(triggerType, triggeredByProvider, now, status, errorCategory, errorSummary);
            run.setCompletedAt(now);
            run.setLastUpdateUser(auditUser);
            run.setLastUpdateDate(now);
            pollRunDao.persist(run);
            pollRunDao.flush();
            return run;
        });
    }

    private static HrmPollRun buildUnsavedRun(
            TriggerType triggerType,
            String triggeredByProvider,
            Instant startedAt,
            RunStatus status,
            String errorCategory,
            String errorSummary) {
        HrmPollRun run = new HrmPollRun();
        run.setTriggerType(triggerType.name());
        run.setTriggeredByProvider(triggeredByProvider);
        run.setStartedAt(startedAt);
        run.setCompletedAt(startedAt);
        run.setStatus(status.name());
        run.setErrorCategory(errorCategory);
        run.setErrorSummary(errorSummary);
        run.setLastUpdateDate(startedAt);
        return run;
    }

    private void requireHrmAdminWritePrivilege(LoggedInInfo loggedInInfo) {
        if (loggedInInfo == null) {
            throw new SecurityException("missing required sec object (_hrm.administrator)");
        }
        boolean allowed = securityInfoManager.hasPrivilege(loggedInInfo, "_hrm.administrator", "w", null)
                || securityInfoManager.hasPrivilege(loggedInInfo, "_admin.hrm", "w", null);
        if (!allowed) {
            throw new SecurityException("missing required sec object (_hrm.administrator)");
        }
    }

    private <T> T inNewTransaction(java.util.function.Supplier<T> work) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template.execute(status -> work.get());
    }

    private <T> T inNewReadOnlyTransaction(java.util.function.Supplier<T> work) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        template.setReadOnly(true);
        return template.execute(status -> work.get());
    }
}
