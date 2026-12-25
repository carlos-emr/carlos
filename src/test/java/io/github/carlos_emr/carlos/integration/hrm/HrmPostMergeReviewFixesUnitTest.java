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
package io.github.carlos_emr.carlos.integration.hrm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.SftpATTRS;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmRoutingService;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmConfigUpdateRequest;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmCredentialVaultException;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmCredentialVaultService;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmDecryptedCredentials;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmPayloadDecryptor;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmAlertEventDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollItemDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollLockDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollRunDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmSftpConfigDao;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmDocumentStorageHelper;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmIngestionPipelineService;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmIngestionResult;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmSchemaValidator;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollItem;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollItem.Outcome;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmFeatureAvailability;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmSftpPollingOrchestrator;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmRemoteFile;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpClient;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpClientFactory;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpClientSkipTestHelper;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Unit tests verifying post-merge Track 2 HRM PR #7433 review and hardening fixes:
 * parent-root unsigned inbox reopening on child amendments, 25 MiB max-file-size alignment,
 * mid-batch distributed lease renewal/loss halt, and retained-file skip advancement.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@DisplayName("Track 2 HRM Post-Merge Review Fixes")
class HrmPostMergeReviewFixesUnitTest {

    private static final String TEST_AES_KEY_HEX = "00112233445566778899aabbccddeeff";

    @Test
    void shouldKeepSignOffOfRootDocument_whenAmendedChildVersionIsIngested(@TempDir Path docDir) throws Exception {
        byte[] amendedXml = Files.readAllBytes(
                Path.of("src/test/resources/hrm/conformance/fake-hrm-version-amended.xml"));
        byte[] ciphertext = aesEcbEncrypt(amendedXml, TEST_AES_KEY_HEX);

        HRMDocument rootDoc = new HRMDocument();
        rootDoc.setId(42);
        rootDoc.setParentReport(null);
        rootDoc.setFormattedName("FAKE-Patient, FAKE-Alice");
        rootDoc.setDob("1980-04-15");

        HRMDocumentToProvider signedRootRoute = new HRMDocumentToProvider();
        signedRootRoute.setId(7);
        signedRootRoute.setHrmDocumentId(42);
        signedRootRoute.setProviderNo("999998");
        signedRootRoute.setSignedOff(1);
        Date reviewedAt = new Date();
        signedRootRoute.setSignedOffTimestamp(reviewedAt);
        signedRootRoute.setViewed(1);

        HRMDocumentDao documentDao = mock(HRMDocumentDao.class);
        when(documentDao.findByHash(anyString())).thenReturn(List.of());
        when(documentDao.findByTransactionFreeHash(anyString())).thenReturn(List.of());
        when(documentDao.findByNonDemographicHash(anyString())).thenReturn(List.of());
        when(documentDao.findByFacilityReportKey(anyString(), anyString(), any())).thenReturn(List.of(rootDoc));
        AtomicInteger idSeq = new AtomicInteger(100);
        doAnswer(inv -> {
            HRMDocument d = inv.getArgument(0);
            d.setId(idSeq.incrementAndGet());
            return null;
        }).when(documentDao).persist(any(HRMDocument.class));

        HRMDocumentToProviderDao providerDao = mock(HRMDocumentToProviderDao.class);
        when(providerDao.findByHrmDocumentId(42)).thenReturn(List.of(signedRootRoute));
        when(providerDao.findByHrmDocumentId(101)).thenReturn(List.of());

        HrmRoutingService routingService = mock(HrmRoutingService.class);
        when(routingService.deliverToProviders(anyInt(), any())).thenReturn(true);

        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any(TransactionDefinition.class)))
                .thenAnswer(inv -> new SimpleTransactionStatus());

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-20T23:00:00Z"), ZoneOffset.UTC);
        HrmIngestionPipelineService pipeline = new HrmIngestionPipelineService(
                new HrmPayloadDecryptor(),
                new HrmSchemaValidator(),
                documentDao,
                mock(HRMDocumentToDemographicDao.class),
                providerDao,
                mock(HrmFacilitySubClassRuleRepository.class),
                mock(HRMCategoryDao.class),
                routingService,
                new HrmDocumentStorageHelper(docDir::toFile, fixedClock),
                txManager,
                fixedClock);

        HrmSftpClient sftp = mock(HrmSftpClient.class);
        when(sftp.downloadFile(eq("Test"), eq("amended.enc"), anyInt())).thenReturn(ciphertext);

        HrmIngestionResult result = pipeline.ingestRemoteFile(
                sftp, "Test", new HrmRemoteFile("amended.enc", ciphertext.length, 0L),
                TEST_AES_KEY_HEX, HrmPayloadDecryptor.DEFAULT_MAX_PAYLOAD_BYTES, true, 1L);

        assertThat(result.outcome()).isEqualTo(Outcome.INGESTED);
        assertThat(signedRootRoute.getSignedOff()).isEqualTo(1);
        assertThat(signedRootRoute.getSignedOffTimestamp()).isEqualTo(reviewedAt);
        assertThat(signedRootRoute.getViewed()).isEqualTo(1);
        verify(providerDao, never()).merge(any());
        verify(routingService).deliverToProviders(eq(101), any());
        verify(routingService).deliverToEarlierHolders(101, 42);
    }

    @Test
    void shouldRejectMaxFileSizeAbove25MiB_toMatchDownstreamReaders() {
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_hrm.administrator"), eq("w"), any())).thenReturn(true);

        HrmCredentialVaultService vault = new HrmCredentialVaultService(
                mock(HrmSftpConfigDao.class), mock(HrmPollItemDao.class), sec, Clock.systemUTC());

        HrmConfigUpdateRequest req = new HrmConfigUpdateRequest();
        req.setSftpPort(22);
        req.setPollIntervalMinutes(30);
        req.setOutageAlertThreshold(3);
        req.setMaxFileSizeBytes(26 * 1024 * 1024);

        LoggedInInfo info = new LoggedInInfo();
        assertThatThrownBy(() -> vault.saveConfig(info, req))
                .isInstanceOf(HrmCredentialVaultException.class)
                .hasMessageContaining("25 MiB");
    }

    @Test
    void shouldHaltRemainingFiles_whenDistributedLeaseOwnershipIsLostMidBatch() throws Exception {
        HrmSftpConfig config = new HrmSftpConfig();
        config.setId(1);
        config.setEnabled(true);
        config.setOutageAlertThreshold(3);

        HrmSftpConfigDao configDao = mock(HrmSftpConfigDao.class);
        when(configDao.findSingleton()).thenReturn(Optional.of(config));
        when(configDao.findSingletonForUpdate()).thenReturn(Optional.of(config));
        when(configDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));

        HrmPollLockDao lockDao = mock(HrmPollLockDao.class);
        when(lockDao.tryAcquireLease(anyString(), anyString(), any(), any(), anyString())).thenReturn(true);
        // Renew succeeds for file 1, then fails for file 2 (another node reclaimed expired lease)
        when(lockDao.renewLease(anyString(), anyString(), any(), any(), anyString()))
                .thenReturn(true, false);
        when(lockDao.releaseLease(anyString(), anyString(), any(), anyString())).thenReturn(true);

        HrmPollRunDao runDao = mock(HrmPollRunDao.class);
        AtomicLong runIds = new AtomicLong(0L);
        doAnswer(inv -> {
            HrmPollRun r = inv.getArgument(0);
            r.setId(runIds.incrementAndGet());
            return null;
        }).when(runDao).persist(any(HrmPollRun.class));

        HrmPollItemDao itemDao = mock(HrmPollItemDao.class);
        when(itemDao.findRetainedProcessedFiles()).thenReturn(List.of());

        HrmDecryptedCredentials creds = new HrmDecryptedCredentials(
                "sftp.example.invalid", 22, "hrmuser", "Test",
                HrmPayloadDecryptor.DEFAULT_MAX_PAYLOAD_BYTES,
                "sftp.example.invalid ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAFAKE",
                null, "FAKE-KEY".getBytes(StandardCharsets.UTF_8), null,
                TEST_AES_KEY_HEX, true, "FOUR_WAY");
        HrmCredentialVaultService vault = mock(HrmCredentialVaultService.class);
        when(vault.loadDecryptedCredentials()).thenReturn(creds);

        HrmSftpClient sftp = mock(HrmSftpClient.class);
        when(sftp.listFiles(eq("Test"), anyInt())).thenReturn(List.of(
                new HrmRemoteFile("file1.enc", 64L, 1L),
                new HrmRemoteFile("file2.enc", 64L, 2L)));
        HrmSftpClientFactory factory = () -> sftp;

        HrmIngestionPipelineService pipeline = mock(HrmIngestionPipelineService.class);
        when(pipeline.ingestRemoteFile(any(), anyString(), any(), anyString(), anyInt(), any(Boolean.class), any()))
                .thenReturn(new HrmIngestionResult(
                        Outcome.INGESTED, Outcome.INGESTED,
                        10, "a".repeat(64), "b".repeat(64), true, null));

        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any(TransactionDefinition.class)))
                .thenAnswer(inv -> new SimpleTransactionStatus());

        HrmSftpPollingOrchestrator orchestrator = new HrmSftpPollingOrchestrator(
                new HrmFeatureAvailability(() -> "ON"),
                configDao, lockDao, runDao, itemDao, mock(HrmAlertEventDao.class),
                vault, pipeline, factory, mock(SecurityInfoManager.class),
                txManager, Clock.fixed(Instant.parse("2026-12-20T23:00:00Z"), ZoneOffset.UTC),
                "node-1", Duration.ofMinutes(15), 500);

        HrmPollRun run = orchestrator.runScheduledPoll();

        assertThat(run.getFilesIngested()).isEqualTo(1);
        assertThat(run.getStatus()).isEqualTo(HrmPollRun.RunStatus.PARTIAL.name());
        verify(pipeline).ingestRemoteFile(
                eq(sftp), eq("Test"), eq(new HrmRemoteFile("file1.enc", 64L, 1L)),
                anyString(), anyInt(), eq(true), eq(1L));
        verify(pipeline, never()).ingestRemoteFile(
                eq(sftp), eq("Test"), eq(new HrmRemoteFile("file2.enc", 64L, 2L)),
                anyString(), anyInt(), eq(true), eq(1L));
    }

    @Test
    void shouldAdvancePastRetainedFilenameHashes_beforeApplyingPerPollCap() throws Exception {
        ChannelSftp.LsEntry entryA = mockLsEntry("001-retained.enc");
        ChannelSftp.LsEntry entryB = mockLsEntry("002-retained.enc");
        ChannelSftp.LsEntry entryC = mockLsEntry("003-new.enc");

        String hashA = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest("001-retained.enc".getBytes(StandardCharsets.UTF_8)));
        String hashB = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest("002-retained.enc".getBytes(StandardCharsets.UTF_8)));

        List<HrmRemoteFile> selected = HrmSftpClientSkipTestHelper.collect(
                List.of(entryA, entryB, entryC), 1, Set.of(hashA, hashB));
        assertThat(selected).extracting(HrmRemoteFile::filename).containsExactly("003-new.enc");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldRestrictRetainedSkipQueryToCommittedOutcomes_preservingFailedFileRetries() {
        jakarta.persistence.EntityManager em = mock(jakarta.persistence.EntityManager.class);
        jakarta.persistence.TypedQuery<HrmPollItem> query = mock(jakarta.persistence.TypedQuery.class);
        org.mockito.ArgumentCaptor<String> jpqlCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.ArgumentCaptor<Object> outcomesCaptor = org.mockito.ArgumentCaptor.forClass(Object.class);

        when(em.createQuery(jpqlCaptor.capture(), eq(HrmPollItem.class))).thenReturn(query);
        when(query.setParameter(eq("committedOutcomes"), outcomesCaptor.capture())).thenReturn(query);
        HrmPollItem retained = new HrmPollItem();
        when(query.getResultList()).thenReturn(List.of(retained));

        HrmPollItemDao dao = new HrmPollItemDao() {
            {
                this.entityManager = em;
            }
        };

        assertThat(dao.findRetainedProcessedFiles()).containsExactly(retained);
        assertThat(jpqlCaptor.getValue()).contains("i.outcome IN (:committedOutcomes)");
        assertThat((List<String>) outcomesCaptor.getValue())
                .containsExactlyInAnyOrder(
                        Outcome.INGESTED.name(),
                        Outcome.DUPLICATE_EXACT.name(),
                        Outcome.ROUTED_EXISTING.name())
                .doesNotContain(
                        Outcome.STORAGE_FAILED.name(),
                        Outcome.PERSIST_FAILED.name(),
                        Outcome.COMMITTED_ACK_FAILED.name(),
                        Outcome.DECRYPT_FAILED.name());
    }

    private static ChannelSftp.LsEntry mockLsEntry(String filename) {
        ChannelSftp.LsEntry entry = mock(ChannelSftp.LsEntry.class);
        SftpATTRS attrs = mock(SftpATTRS.class);
        when(entry.getFilename()).thenReturn(filename);
        when(entry.getAttrs()).thenReturn(attrs);
        when(attrs.isDir()).thenReturn(false);
        when(attrs.isLink()).thenReturn(false);
        when(attrs.getSize()).thenReturn(128L);
        when(attrs.getMTime()).thenReturn(1700000000);
        return entry;
    }

    private static byte[] aesEcbEncrypt(byte[] plaintext, String hexKey) throws Exception {
        byte[] keyBytes = HexFormat.of().parseHex(hexKey);
        Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keyBytes, "AES"));
        return cipher.doFinal(plaintext);
    }
}
