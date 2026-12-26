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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun.RunStatus;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmRemoteFile;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmRemoteFilenameValidator;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpClient;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpException;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpException.Category;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Unit tests for {@link HrmSftpPollingOrchestrator} verifying Ontario region guard,
 * enabled flag guard, distributed lease locking, partial-batch isolation, consecutive
 * failure outage alerts, immediate {@code HOST_KEY_MISMATCH} alerting, and RBAC.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("HRM SFTP Polling Orchestrator")
class HrmSftpPollingOrchestratorUnitTest {

    private HrmSftpConfigDao configDao;
    private HrmPollLockDao lockDao;
    private HrmPollRunDao runDao;
    private HrmPollItemDao itemDao;
    private HrmAlertEventDao alertDao;
    private HrmCredentialVaultService vaultService;
    private HrmIngestionPipelineService pipelineService;
    private HrmSftpClient sftpClient;
    private SecurityInfoManager securityInfoManager;
    private PlatformTransactionManager txManager;
    private Clock fixedClock;
    private HrmSftpConfig config;
    private List<HrmAlertEvent> savedAlerts;
    private List<HrmPollItem> savedItems;
    private AtomicLong runIdSeq;

    @BeforeEach
    void setUp() {
        configDao = mock(HrmSftpConfigDao.class);
        lockDao = mock(HrmPollLockDao.class);
        runDao = mock(HrmPollRunDao.class);
        itemDao = mock(HrmPollItemDao.class);
        alertDao = mock(HrmAlertEventDao.class);
        vaultService = mock(HrmCredentialVaultService.class);
        pipelineService = mock(HrmIngestionPipelineService.class);
        sftpClient = mock(HrmSftpClient.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        txManager = mock(PlatformTransactionManager.class);
        fixedClock = Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC);

        savedAlerts = new ArrayList<>();
        savedItems = new ArrayList<>();
        runIdSeq = new AtomicLong(10L);

        config = new HrmSftpConfig();
        config.setEnabled(true);
        config.setSftpHost("hrm.example.invalid");
        config.setSftpUsername("FAKE-USER");
        config.setHostKeyFingerprint("SHA256:FAKEPIN");
        config.setOutageAlertThreshold(3);

        when(txManager.getTransaction(any(TransactionDefinition.class))).thenAnswer(inv -> new SimpleTransactionStatus());
        when(configDao.findSingleton()).thenAnswer(inv -> Optional.of(config));
        when(configDao.findSingletonForUpdate()).thenAnswer(inv -> Optional.of(config));
        when(configDao.saveOrUpdate(any(HrmSftpConfig.class))).thenAnswer(inv -> inv.getArgument(0));
        when(lockDao.tryAcquireLease(anyString(), anyString(), any(), anyString())).thenReturn(true);
        when(lockDao.renewLease(anyString(), anyString(), any(), anyString())).thenReturn(true);
        when(lockDao.releaseLease(anyString(), anyString(), any(), anyString())).thenReturn(true);
        doAnswer(inv -> {
            HrmPollRun r = inv.getArgument(0);
            r.setId(runIdSeq.incrementAndGet());
            return null;
        }).when(runDao).persist(any(HrmPollRun.class));
        when(runDao.findById(any())).thenReturn(Optional.empty());
        doAnswer(inv -> {
            savedAlerts.add(inv.getArgument(0));
            return null;
        }).when(alertDao).persist(any(HrmAlertEvent.class));
        doAnswer(inv -> {
            savedItems.add(inv.getArgument(0));
            return null;
        }).when(itemDao).persist(any(HrmPollItem.class));
        when(vaultService.loadDecryptedCredentials()).thenAnswer(inv -> new HrmDecryptedCredentials(
                "hrm.example.invalid", 22, "FAKE-USER", "Test", 25 * 1024 * 1024,
                null, "SHA256:FAKEPIN",
                "FAKE-SSH-KEY".getBytes(StandardCharsets.UTF_8), null,
                "00112233445566778899aabbccddeeff", true, "FOUR_WAY"));
    }

    @Test
    void shouldSkipWithoutTouchingDatabase_whenNonOntarioDeployment() {
        HrmSftpPollingOrchestrator bcOrchestrator = newOrchestrator("BC");

        HrmPollRun run = bcOrchestrator.runScheduledPoll();

        assertThat(run.getStatus()).isEqualTo(RunStatus.DISABLED.name());
        assertThat(run.getErrorCategory()).isEqualTo("NON_ONTARIO_DEPLOYMENT");
        assertThat(bcOrchestrator.getActivePollIntervalMinutes()).isEqualTo(-1);
        verifyNoInteractions(configDao, lockDao, runDao, itemDao, alertDao, sftpClient);
    }

    @Test
    void shouldPollEveryThirtyMinutes_whenAShorterIntervalIsStored() {
        config.setPollIntervalMinutes(1);
        assertThat(newOrchestrator("ON").getActivePollIntervalMinutes()).isEqualTo(30);

        config.setPollIntervalMinutes(45);
        assertThat(newOrchestrator("ON").getActivePollIntervalMinutes()).isEqualTo(45);
    }

    @Test
    void shouldRecordSkippedLocked_whenAnotherNodeHoldsDistributedLease() {
        when(lockDao.tryAcquireLease(anyString(), anyString(), any(), anyString())).thenReturn(false);
        HrmSftpPollingOrchestrator orchestrator = newOrchestrator("ON");

        HrmPollRun run = orchestrator.runScheduledPoll();

        assertThat(run.getStatus()).isEqualTo(RunStatus.SKIPPED_LOCKED.name());
        verifyNoInteractions(sftpClient, pipelineService);
        verify(lockDao, never()).releaseLease(anyString(), anyString(), any(), anyString());
    }

    @Test
    void shouldContinueProcessingRemainingFilesAndMarkPartial_whenMiddleFileFailsDecryption() throws Exception {
        HrmRemoteFile f1 = new HrmRemoteFile("FAKE-1.enc", 128, 1700000001L);
        HrmRemoteFile f2 = new HrmRemoteFile("FAKE-2-bad.enc", 128, 1700000002L);
        HrmRemoteFile f3 = new HrmRemoteFile("FAKE-3.enc", 128, 1700000003L);
        when(sftpClient.listFiles("Test", 500)).thenReturn(List.of(f1, f2, f3));

        when(pipelineService.ingestRemoteFile(eq(sftpClient), eq("Test"), eq(f1), anyString(), anyInt(), anyBoolean(), any()))
                .thenReturn(new HrmIngestionResult(Outcome.INGESTED, Outcome.INGESTED, 1,
                        HrmRemoteFilenameValidator.sha256Hex(f1.filename()), "a".repeat(64), true, null));
        when(pipelineService.ingestRemoteFile(eq(sftpClient), eq("Test"), eq(f2), anyString(), anyInt(), anyBoolean(), any()))
                .thenReturn(new HrmIngestionResult(Outcome.DECRYPT_FAILED, null, null,
                        HrmRemoteFilenameValidator.sha256Hex(f2.filename()), null, false, "DECRYPTION_FAILED"));
        when(pipelineService.ingestRemoteFile(eq(sftpClient), eq("Test"), eq(f3), anyString(), anyInt(), anyBoolean(), any()))
                .thenReturn(new HrmIngestionResult(Outcome.INGESTED, Outcome.INGESTED, 3,
                        HrmRemoteFilenameValidator.sha256Hex(f3.filename()), "b".repeat(64), true, null));

        HrmSftpPollingOrchestrator orchestrator = newOrchestrator("ON");
        HrmPollRun run = orchestrator.runScheduledPoll();

        assertThat(run.getStatus()).isEqualTo(RunStatus.PARTIAL.name());
        assertThat(run.getFilesDiscovered()).isEqualTo(3);
        assertThat(run.getFilesIngested()).isEqualTo(2);
        assertThat(run.getFilesFailed()).isEqualTo(1);
        assertThat(savedItems).hasSize(3);
        assertThat(savedItems).allSatisfy(item -> assertThat(item.getRemoteFilenameSha256()).hasSize(64));
        assertThat(savedAlerts)
                .extracting(HrmAlertEvent::getAlertType)
                .containsExactly(AlertType.DECRYPT_FAILURE.name());
        org.mockito.ArgumentCaptor<String> acquiredToken = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(lockDao).tryAcquireLease(anyString(), acquiredToken.capture(), any(), eq("SYSTEM"));
        assertThat(acquiredToken.getValue()).matches("^test-node-1:[0-9a-f-]{36}$");
        verify(lockDao).releaseLease(anyString(), eq(acquiredToken.getValue()), any(), eq("SYSTEM"));
    }

    @Test
    void shouldRaiseOutageAlertAndResetCounter_whenThresholdReachedThenRecovered() throws Exception {
        doThrow(new HrmSftpException(Category.CONNECTION_FAILED, "Connection timed out"))
                .when(sftpClient).connect(any());

        HrmSftpPollingOrchestrator orchestrator = newOrchestrator("ON");

        orchestrator.runScheduledPoll();
        assertThat(config.getConsecutiveFailureCount()).isEqualTo(1);
        assertThat(savedAlerts).isEmpty();

        orchestrator.runScheduledPoll();
        assertThat(config.getConsecutiveFailureCount()).isEqualTo(2);
        assertThat(savedAlerts).isEmpty();

        orchestrator.runScheduledPoll();
        assertThat(config.getConsecutiveFailureCount()).isEqualTo(3);
        assertThat(savedAlerts).hasSize(1);
        assertThat(savedAlerts.get(0).getAlertType()).isEqualTo(AlertType.SFTP_OUTAGE.name());
        assertThat(savedAlerts.get(0).getSeverity()).isEqualTo(Severity.CRITICAL.name());

        // Now recover and verify consecutive failure counter resets to 0.
        doAnswer(inv -> null).when(sftpClient).connect(any());
        when(sftpClient.listFiles("Test", 500)).thenReturn(List.of());

        HrmPollRun recovered = orchestrator.runScheduledPoll();
        assertThat(recovered.getStatus()).isEqualTo(RunStatus.SUCCESS.name());
        assertThat(config.getConsecutiveFailureCount()).isZero();
        assertThat(config.getLastSuccessAt()).isNotNull();
    }

    @Test
    void shouldRaiseCriticalHostKeyMismatchAlertImmediately_onFirstMismatch() throws Exception {
        doThrow(new HrmSftpException(Category.HOST_KEY_MISMATCH, "Server host key mismatch"))
                .when(sftpClient).connect(any());

        HrmSftpPollingOrchestrator orchestrator = newOrchestrator("ON");
        HrmPollRun run = orchestrator.runScheduledPoll();

        assertThat(run.getStatus()).isEqualTo(RunStatus.FAILED.name());
        assertThat(run.getErrorCategory()).isEqualTo(Category.HOST_KEY_MISMATCH.name());
        assertThat(config.getConsecutiveFailureCount()).isEqualTo(1);
        assertThat(savedAlerts).hasSize(1);
        assertThat(savedAlerts.get(0).getAlertType()).isEqualTo(AlertType.HOST_KEY_MISMATCH.name());
        assertThat(savedAlerts.get(0).getSeverity()).isEqualTo(Severity.CRITICAL.name());
    }

    @Test
    void shouldEnforceAdminPrivilegeAndAudit_onTriggerManualPoll() throws Exception {
        LoggedInInfo denied = mock(LoggedInInfo.class);
        when(securityInfoManager.hasPrivilege(eq(denied), eq("_hrm.administrator"), eq("w"), isNull())).thenReturn(false);
        when(securityInfoManager.hasPrivilege(eq(denied), eq("_admin.hrm"), eq("w"), isNull())).thenReturn(false);

        HrmSftpPollingOrchestrator orchestrator = newOrchestrator("ON");
        assertThatThrownBy(() -> orchestrator.triggerManualPoll(denied))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_hrm.administrator)");

        LoggedInInfo admin = mock(LoggedInInfo.class);
        when(admin.getLoggedInProviderNo()).thenReturn("999998");
        when(securityInfoManager.hasPrivilege(eq(admin), eq("_admin.hrm"), eq("w"), isNull())).thenReturn(true);
        when(sftpClient.listFiles("Test", 500)).thenReturn(List.of());

        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            HrmPollRun manualRun = orchestrator.triggerManualPoll(admin);
            assertThat(manualRun.getTriggerType()).isEqualTo(HrmPollRun.TriggerType.MANUAL.name());
            assertThat(manualRun.getTriggeredByProvider()).isEqualTo("999998");
            assertThat(manualRun.getStatus()).isEqualTo(RunStatus.SUCCESS.name());
            logAction.verify(() -> LogAction.addLogSynchronous(eq(admin), eq("hrm.poll.manual"), eq("trigger=MANUAL")));
        }
    }

    @Test
    void shouldCountRunAsFailed_whenEveryFileFailed() throws Exception {
        config.setOutageAlertThreshold(2);
        HrmRemoteFile file = new HrmRemoteFile("FAKE-1.enc", 128, 1700000001L);
        when(sftpClient.listFiles("Test", 500)).thenReturn(List.of(file));
        when(pipelineService.ingestRemoteFile(any(), anyString(), any(), anyString(), anyInt(), anyBoolean(), any()))
                .thenReturn(new HrmIngestionResult(Outcome.DECRYPT_FAILED, null, null,
                        HrmRemoteFilenameValidator.sha256Hex(file.filename()), null, false, "DECRYPTION_FAILED"));
        HrmSftpPollingOrchestrator orchestrator = newOrchestrator("ON");

        HrmPollRun run = orchestrator.runScheduledPoll();

        assertThat(run.getStatus()).isEqualTo(RunStatus.FAILED.name());
        assertThat(config.getConsecutiveFailureCount()).isEqualTo(1);
        assertThat(config.getLastFailureCategory()).isEqualTo("INGESTION_FAILED");
        assertThat(config.getLastSuccessAt()).isNull();

        orchestrator.runScheduledPoll();
        assertThat(savedAlerts).extracting(HrmAlertEvent::getAlertType).contains(AlertType.SFTP_OUTAGE.name());
    }

    @Test
    void shouldReleaseSkippedFilesAndPoll_onlyForAnHrmAdministrator() throws Exception {
        when(sftpClient.listFiles("Test", 500)).thenReturn(List.of());
        when(itemDao.releaseQuarantinedFiles("999998", fixedClock.instant())).thenReturn(3);
        HrmSftpPollingOrchestrator orchestrator = newOrchestrator("ON");

        LoggedInInfo denied = mock(LoggedInInfo.class);
        assertThatThrownBy(() -> orchestrator.retrySkippedFiles(denied))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_hrm.administrator)");
        verify(itemDao, never()).releaseQuarantinedFiles(any(), any());

        LoggedInInfo admin = mock(LoggedInInfo.class);
        when(admin.getLoggedInProviderNo()).thenReturn("999998");
        when(securityInfoManager.hasPrivilege(eq(admin), eq("_admin.hrm"), eq("w"), isNull())).thenReturn(true);
        try (MockedStatic<LogAction> logAction = mockStatic(LogAction.class)) {
            HrmPollRun run = orchestrator.retrySkippedFiles(admin);
            assertThat(run.getTriggerType()).isEqualTo(HrmPollRun.TriggerType.MANUAL.name());
            assertThat(run.getStatus()).isEqualTo(RunStatus.SUCCESS.name());
            logAction.verify(() -> LogAction.addLogSynchronous(eq(admin), eq("hrm.poll.retry"), eq("skippedFiles=3")));
        }
        verify(itemDao).releaseQuarantinedFiles("999998", fixedClock.instant());
    }

    @Test
    void shouldPropagateLeaseLostFromDeleteStoredFiles_andNotResetConsecutiveFailureCount() throws Exception {
        config.setConsecutiveFailureCount(2);
        HrmRemoteFile storedFile = new HrmRemoteFile("FAKE-STORED-1.enc", 128L, 1700000001L);
        HrmPollItem prior = new HrmPollItem();
        prior.setId(50L);
        prior.setPollRunId(9L);
        prior.setRemoteFilenameSha256(HrmRemoteFilenameValidator.sha256Hex(storedFile.filename()));
        prior.setRemoteSizeBytes(128L);
        prior.setRemoteModifiedEpochSeconds(1700000001L);
        prior.setOutcome(Outcome.COMMITTED_ACK_FAILED.name());
        prior.setHrmDocumentId(77);
        prior.setPayloadSha256("a".repeat(64));
        prior.setRemoteDeleted(false);

        when(itemDao.findLastResultsOfFilesLeftOnServer()).thenReturn(List.of(prior));
        when(sftpClient.listFiles(eq("Test"), eq(Integer.MAX_VALUE), any()))
                .thenReturn(List.of())
                .thenReturn(List.of(storedFile));
        when(lockDao.renewLease(anyString(), anyString(), any(), anyString())).thenReturn(false);

        HrmSftpPollingOrchestrator orchestrator = newOrchestrator("ON");
        HrmPollRun run = orchestrator.runScheduledPoll();

        assertThat(run.getStatus()).isEqualTo(RunStatus.PARTIAL.name());
        assertThat(run.getErrorCategory()).isEqualTo("LEASE_LOST");
        assertThat(config.getConsecutiveFailureCount()).isEqualTo(3);
        assertThat(config.getLastSuccessAt()).isNull();
        verify(sftpClient, never()).deleteFile(anyString(), anyString());
    }

    @Test
    void shouldCountUnfinishedRunsByMonotonicRunId_evenWhenClockSteppedBackward() throws Exception {
        config.setLastSuccessAt(Instant.parse("2026-12-20T12:00:00Z"));
        when(runDao.findLastWithoutFailure()).thenReturn(5L);

        HrmPollRun beforeLastSuccess = new HrmPollRun();
        beforeLastSuccess.setId(4L);
        beforeLastSuccess.setStatus(RunStatus.RUNNING.name());
        beforeLastSuccess.setStartedAt(Instant.parse("2026-12-20T12:30:00Z"));

        HrmPollRun afterLastSuccessWithSteppedBackClock = new HrmPollRun();
        afterLastSuccessWithSteppedBackClock.setId(6L);
        afterLastSuccessWithSteppedBackClock.setStatus(RunStatus.RUNNING.name());
        afterLastSuccessWithSteppedBackClock.setStartedAt(Instant.parse("2026-12-20T11:30:00Z"));

        when(runDao.findByStatus(RunStatus.RUNNING))
                .thenReturn(List.of(beforeLastSuccess, afterLastSuccessWithSteppedBackClock));
        doThrow(new HrmSftpException(Category.CONNECTION_FAILED, "FAKE unreachable"))
                .when(sftpClient).connect(any());

        HrmSftpPollingOrchestrator orchestrator = newOrchestrator("ON");
        orchestrator.runScheduledPoll();

        assertThat(beforeLastSuccess.getStatus()).isEqualTo(RunStatus.FAILED.name());
        assertThat(afterLastSuccessWithSteppedBackClock.getStatus()).isEqualTo(RunStatus.FAILED.name());
        // Only run 6 (id > 5) counts toward consecutive failures, plus the failed connection in this poll = 2.
        assertThat(config.getConsecutiveFailureCount()).isEqualTo(2);
    }

    private HrmSftpPollingOrchestrator newOrchestrator(String billRegion) {
        return new HrmSftpPollingOrchestrator(
                new HrmFeatureAvailability(() -> billRegion),
                configDao,
                lockDao,
                runDao,
                itemDao,
                alertDao,
                vaultService,
                pipelineService,
                () -> sftpClient,
                securityInfoManager,
                txManager,
                fixedClock,
                "test-node-1",
                Duration.ofMinutes(10),
                500);
    }
}
