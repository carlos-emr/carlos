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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmRoutingService;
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
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmSchemaValidator;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmAlertEvent;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollItem;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun.RunStatus;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier.EventType;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmFeatureAvailability;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmReportStatusBanner;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmReportStatusBanner.StatusKind;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmSftpPollingOrchestrator;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmRemoteFile;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpClient;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpClientFactory;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpConnectionSpec;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpException;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpException.Category;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmBinaryDownloadController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Offline end-to-end OntarioMD HRM v4.3 conformance harness driving the real AES-128-ECB
 * decryptor, XSD 1.1.2 validator, OSCAR 19 MD5 deduplicator, durable {@code DOCUMENT_DIR}
 * writer, clinical routing service, and distributed polling orchestrator against an in-memory
 * mock {@link HrmSftpClient} serving all synthetic {@code FAKE-*} conformance fixtures.
 *
 * <p>Covers full positive fixture ingestion, consecutive SFTP outage alerting &amp; backlog
 * recovery, immediate fail-closed host-key mismatch alerting, partial-batch resilience, and
 * strict Log4j 2 zero-PHI / zero-secret log redaction verification.</p>
 *
 * @since 2026-12-20
 */
@Tag("unit")
@DisplayName("OntarioMD HRM v4.3 End-to-End Mock SFTP & Resilience Conformance Harness")
class HrmConformanceHarnessUnitTest extends CarlosUnitTestBase {

    private static final Path FIXTURES_DIR = Path.of("src", "test", "resources", "hrm", "conformance");
    private static final String TEST_EPHEMERAL_SSH_PEM =
            "-----BEGIN OPENSSH PRIVATE KEY-----\nTEST-ONLY-EPHEMERAL-KEY-MATERIAL-NOT-REAL\n-----END OPENSSH PRIVATE KEY-----";

    private static final List<String> POSITIVE_FIXTURES_ORDERED = List.of(
            "fake-hrm-text-mr.xml",
            "fake-hrm-duplicate-exact.xml",
            "fake-hrm-cross-recipient.xml",
            "fake-hrm-binary-pdf.xml",
            "fake-hrm-binary-rtf.xml",
            "fake-hrm-binary-tiff.xml",
            "fake-hrm-binary-html.xml",
            "fake-hrm-enotification-adt.xml",
            "fake-hrm-cno-8digit.xml",
            "fake-hrm-cno-9char-prefixed.xml",
            "fake-hrm-version-initial.xml",
            "fake-hrm-version-amended.xml",
            "fake-hrm-version-cancelled.xml",
            "fake-hrm-optional-nodes.xml",
            "fake-hrm-multi-obr.xml");

    private String previousDocDir;
    private String previousBillRegion;
    private String ephemeralAesKeyHex;

    @BeforeEach
    void setUp() {
        previousDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        previousBillRegion = CarlosProperties.getInstance().getProperty("billregion");
        CarlosProperties.getInstance().setProperty("billregion", "ON");
        registerMock(OscarLogDao.class, mock(OscarLogDao.class));

        // Generate fresh ephemeral 128-bit AES test key (never hardcoded real credentials)
        byte[] keyBytes = new byte[16];
        new SecureRandom().nextBytes(keyBytes);
        ephemeralAesKeyHex = HexFormat.of().formatHex(keyBytes);
    }

    @AfterEach
    void tearDown() {
        restoreProperty("DOCUMENT_DIR", previousDocDir);
        restoreProperty("billregion", previousBillRegion);
    }

    @Test
    void shouldIngestAllFifteenPositiveFixturesEndToEnd_withDeduplicationVersionsENotifCnoAndPostCommitDelete(
            @TempDir Path tempDocDir) throws Exception {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", tempDocDir.toString());
        InMemoryHrmEnvironment env = new InMemoryHrmEnvironment(tempDocDir, ephemeralAesKeyHex);

        // Encrypt every positive fixture and stage in the in-memory SFTP inbox
        int seq = 1;
        for (String fixture : POSITIVE_FIXTURES_ORDERED) {
            byte[] plainXml = Files.readAllBytes(FIXTURES_DIR.resolve(fixture));
            byte[] cipherBytes = encryptAes128Ecb(plainXml, ephemeralAesKeyHex);
            String remoteName = String.format("%02d_%s.enc", seq++, fixture.replace(".xml", ""));
            env.sftpServer.stageFile(remoteName, cipherBytes);
        }

        HrmPollRun run = env.orchestrator.runScheduledPoll();

        assertThat(run.getStatus()).isEqualTo(RunStatus.SUCCESS.name());
        assertThat(run.getFilesDiscovered()).isEqualTo(15);
        assertThat(run.getFilesIngested()).isEqualTo(13); // 15 - 1 exact dup - 1 cross-recipient
        assertThat(run.getFilesDuplicate()).isEqualTo(2);
        assertThat(run.getFilesFailed()).isZero();
        // Every single file must be deleted remotely strictly after DB commit
        assertThat(env.sftpServer.remainingFiles()).isEmpty();
        assertThat(env.sftpServer.deletedFiles()).hasSize(15);
        assertThat(env.documents).hasSize(13);

        // 1. Exact duplicate incremented numDuplicatesReceived without creating a second row
        HRMDocument mrDoc = env.findDocByReportNo("FAKE-MR-1001");
        assertThat(mrDoc).isNotNull();
        assertThat(mrDoc.getNumDuplicatesReceived()).isEqualTo(1);
        // 2. Cross-recipient re-delivery routed existing document to both D123456 (999100) and D654321 (999200)
        List<String> mrProviders = env.providerNosFor(mrDoc.getId());
        assertThat(mrProviders).containsExactlyInAnyOrder("999100", "999200");

        // 3. Version chain (preliminary P -> changed and signed S -> cancelled C) linked to initial root ID
        List<HRMDocument> versionChain = env.documents.stream()
                .filter(d -> "FAKE-VER-8001".equals(d.getSourceFacilityReportNo()))
                .toList();
        assertThat(versionChain).hasSize(3);
        Integer rootVerId = versionChain.get(0).getId();
        assertThat(versionChain.get(0).getParentReport()).isNull();
        assertThat(versionChain.get(1).getParentReport()).isEqualTo(rootVerId);
        assertThat(versionChain.get(2).getParentReport()).isEqualTo(rootVerId);
        assertThat(HrmReportStatusBanner.classify(versionChain.get(0).getReportStatus()).kind())
                .isEqualTo(StatusKind.PRELIMINARY);
        assertThat(HrmReportStatusBanner.classify(versionChain.get(1).getReportStatus()).kind())
                .isEqualTo(StatusKind.FINAL);
        assertThat(HrmReportStatusBanner.classify(versionChain.get(2).getReportStatus()).kind())
                .isEqualTo(StatusKind.CANCELLED);

        // 4. eNotification ADT->CHRIS->HRM classification
        HRMDocument eNotifDoc = env.findDocByReportNo("FAKE-ENOTIF-6001");
        assertThat(eNotifDoc).isNotNull();
        var eNotifMeta = HrmENotificationClassifier.classify(eNotifDoc, true);
        assertThat(eNotifMeta.eNotification()).isTrue();
        assertThat(eNotifMeta.eventType()).isEqualTo(EventType.ED_VISIT);

        // 5. 8-digit CNO (unprefixed & 9-char N-prefixed) both routed cleanly to NP provider 999300
        assertThat(env.providerNosFor(env.findDocByReportNo("FAKE-CNO8-7001").getId())).contains("999300");
        assertThat(env.providerNosFor(env.findDocByReportNo("FAKE-CNO9-7002").getId())).contains("999300");

        // 6. Multi-OBR fixture persisted all 3 accompanying subclasses with only the first active
        HRMDocument multiObrDoc = env.findDocByReportNo("FAKE-MOBR-10001");
        List<HRMDocumentSubClass> multiSubs = env.subClasses.stream()
                .filter(s -> Objects.equals(s.getHrmDocumentId(), multiObrDoc.getId()))
                .toList();
        assertThat(multiSubs).hasSize(3);
        assertThat(multiSubs.stream().filter(HRMDocumentSubClass::isActive).count()).isEqualTo(1);

        // 7. Binary attachments content-type & strict inline allowlist verification
        HrmSchemaValidator validator = new HrmSchemaValidator();
        HRMReport pdfReport = validator.validateAndUnmarshal(
                Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-binary-pdf.xml")), 26214400, null);
        HRMReport tiffReport = validator.validateAndUnmarshal(
                Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-binary-tiff.xml")), 26214400, null);
        HRMReport rtfReport = validator.validateAndUnmarshal(
                Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-binary-rtf.xml")), 26214400, null);
        HRMReport htmlReport = validator.validateAndUnmarshal(
                Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-binary-html.xml")), 26214400, null);

        assertThat(HrmBinaryDownloadController.dispositionFor(
                "inline", HrmBinaryDownloadController.contentTypeForExtension(pdfReport.getFileExtension())))
                .isEqualTo("inline");
        assertThat(HrmBinaryDownloadController.dispositionFor(
                "inline", HrmBinaryDownloadController.contentTypeForExtension(tiffReport.getFileExtension())))
                .isEqualTo("inline");
        assertThat(HrmBinaryDownloadController.dispositionFor(
                "inline", HrmBinaryDownloadController.contentTypeForExtension(rtfReport.getFileExtension())))
                .isEqualTo("attachment");
        assertThat(HrmBinaryDownloadController.dispositionFor(
                "inline", HrmBinaryDownloadController.contentTypeForExtension(htmlReport.getFileExtension())))
                .isEqualTo("attachment");

        // 8. Every persisted file physically exists inside DOCUMENT_DIR
        for (HRMDocument doc : env.documents) {
            assertThat(tempDocDir.resolve(doc.getReportFile())).exists().isRegularFile();
        }
    }

    @Test
    void shouldRaiseOutageAlertAfterThresholdFailures_andResetCounterOnRecoveryPoll(@TempDir Path tempDocDir)
            throws Exception {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", tempDocDir.toString());
        InMemoryHrmEnvironment env = new InMemoryHrmEnvironment(tempDocDir, ephemeralAesKeyHex);
        env.config.setOutageAlertThreshold(3);

        // Simulate 3 consecutive SFTP connection outages
        env.sftpServer.setConnectFailure(new HrmSftpException(Category.CONNECTION_FAILED, "simulated outage"));
        for (int attempt = 1; attempt <= 3; attempt++) {
            HrmPollRun failedRun = env.orchestrator.runScheduledPoll();
            assertThat(failedRun.getStatus()).isEqualTo(RunStatus.FAILED.name());
            assertThat(env.config.getConsecutiveFailureCount()).isEqualTo(attempt);
        }
        assertThat(env.alerts)
                .anySatisfy(alert -> {
                    assertThat(alert.getAlertType()).isEqualTo(HrmAlertEvent.AlertType.SFTP_OUTAGE.name());
                    assertThat(alert.getSeverity()).isEqualTo(HrmAlertEvent.Severity.CRITICAL.name());
                });

        // Recover SFTP server with backlogged encrypted report
        env.sftpServer.setConnectFailure(null);
        byte[] encryptedBacklog = encryptAes128Ecb(
                Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-text-mr.xml")), ephemeralAesKeyHex);
        env.sftpServer.stageFile("backlog_01.enc", encryptedBacklog);

        HrmPollRun recovered = env.orchestrator.runScheduledPoll();
        assertThat(recovered.getStatus()).isEqualTo(RunStatus.SUCCESS.name());
        assertThat(recovered.getFilesIngested()).isEqualTo(1);
        assertThat(env.config.getConsecutiveFailureCount()).isZero();
        assertThat(env.sftpServer.remainingFiles()).isEmpty();
    }

    @Test
    void shouldFailClosedImmediatelyOnHostKeyMismatch_withoutListingOrDeletingFiles(@TempDir Path tempDocDir)
            throws Exception {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", tempDocDir.toString());
        InMemoryHrmEnvironment env = new InMemoryHrmEnvironment(tempDocDir, ephemeralAesKeyHex);
        env.config.setOutageAlertThreshold(5);

        byte[] encryptedValid = encryptAes128Ecb(
                Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-text-mr.xml")), ephemeralAesKeyHex);
        env.sftpServer.stageFile("untouched_01.enc", encryptedValid);
        env.sftpServer.setConnectFailure(new HrmSftpException(Category.HOST_KEY_MISMATCH, "pin mismatch"));

        HrmPollRun run = env.orchestrator.runScheduledPoll();
        assertThat(run.getStatus()).isEqualTo(RunStatus.FAILED.name());
        assertThat(run.getErrorCategory()).isEqualTo(Category.HOST_KEY_MISMATCH.name());
        assertThat(env.sftpServer.remainingFiles()).containsExactly("untouched_01.enc");
        assertThat(env.sftpServer.deletedFiles()).isEmpty();
        assertThat(env.alerts)
                .hasSize(1)
                .first()
                .satisfies(alert -> {
                    assertThat(alert.getAlertType()).isEqualTo(HrmAlertEvent.AlertType.HOST_KEY_MISMATCH.name());
                    assertThat(alert.getSeverity()).isEqualTo(HrmAlertEvent.Severity.CRITICAL.name());
                });
    }

    @Test
    void shouldHandlePartialBatchResilience_andLeakZeroPhiOrSecretsInLogsAndAuditRows(@TempDir Path tempDocDir)
            throws Exception {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", tempDocDir.toString());
        InMemoryHrmEnvironment env = new InMemoryHrmEnvironment(tempDocDir, ephemeralAesKeyHex);

        // Stage 1 corrupt ciphertext + 1 XXE XML + 1 schema-invalid XML + 2 valid encrypted reports
        env.sftpServer.stageFile("01_corrupt.enc",
                Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-corrupt-ciphertext.enc")));
        env.sftpServer.stageFile("02_xxe.enc",
                encryptAes128Ecb(Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-xxe.xml")), ephemeralAesKeyHex));
        env.sftpServer.stageFile("03_invalid_schema.enc",
                encryptAes128Ecb(
                        Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-invalid-schema.xml")), ephemeralAesKeyHex));
        env.sftpServer.stageFile("04_valid_text.enc",
                encryptAes128Ecb(
                        Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-text-mr.xml")), ephemeralAesKeyHex));
        env.sftpServer.stageFile("05_valid_pdf.enc",
                encryptAes128Ecb(
                        Files.readAllBytes(FIXTURES_DIR.resolve("fake-hrm-binary-pdf.xml")), ephemeralAesKeyHex));

        CapturingLogAppender logCapture = attachLogCapture();
        try {
            HrmPollRun run = env.orchestrator.runScheduledPoll();

            assertThat(run.getStatus()).isEqualTo(RunStatus.PARTIAL.name());
            assertThat(run.getFilesDiscovered()).isEqualTo(5);
            assertThat(run.getFilesIngested()).isEqualTo(2);
            assertThat(run.getFilesFailed()).isEqualTo(3);

            // Only the 2 committed valid files were deleted on remote SFTP; the 3 invalid files stay untouched!
            assertThat(env.sftpServer.deletedFiles())
                    .containsExactlyInAnyOrder("04_valid_text.enc", "05_valid_pdf.enc");
            assertThat(env.sftpServer.remainingFiles())
                    .containsExactlyInAnyOrder("01_corrupt.enc", "02_xxe.enc", "03_invalid_schema.enc");

            // Collect every captured log line + every operational audit string across run/items/alerts
            StringBuilder auditAndLogs = new StringBuilder();
            for (String line : logCapture.messages) {
                auditAndLogs.append(line).append('\n');
            }
            auditAndLogs.append(run.getErrorSummary()).append('\n');
            for (HrmPollItem item : env.pollItems) {
                auditAndLogs.append(item.getRemoteFilenameSha256()).append(' ')
                        .append(item.getErrorCode()).append('\n');
            }
            for (HrmAlertEvent alert : env.alerts) {
                auditAndLogs.append(alert.getMessage()).append('\n');
            }
            String combined = auditAndLogs.toString();

            // Zero PHI and zero secret leakage across logs and operational audit rows
            assertThat(combined)
                    .doesNotContain("FAKE-Alice")
                    .doesNotContain("FAKE-Patient")
                    .doesNotContain("9999990001")
                    .doesNotContain("FAKE-CLINICAL-REPORT-BODY")
                    .doesNotContain(ephemeralAesKeyHex)
                    .doesNotContain("TEST-ONLY-EPHEMERAL-KEY-MATERIAL")
                    .doesNotContain("BEGIN OPENSSH PRIVATE KEY");
        } finally {
            detachLogCapture(logCapture);
        }
    }

    private static byte[] encryptAes128Ecb(byte[] plaintext, String hexKey) throws Exception {
        byte[] keyBytes = HexFormat.of().parseHex(hexKey);
        Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(keyBytes, "AES"));
        return cipher.doFinal(plaintext);
    }

    private static void restoreProperty(String key, String previous) {
        if (previous == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previous);
        }
    }

    private static CapturingLogAppender attachLogCapture() {
        LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        Configuration config = ctx.getConfiguration();
        CapturingLogAppender appender = new CapturingLogAppender("HrmConformanceLogCapture");
        appender.start();
        config.addAppender(appender);
        LoggerConfig rootLogger = config.getLoggerConfig(LogManager.ROOT_LOGGER_NAME);
        rootLogger.addAppender(appender, Level.INFO, null);
        ctx.updateLoggers();
        return appender;
    }

    private static void detachLogCapture(CapturingLogAppender appender) {
        LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        Configuration config = ctx.getConfiguration();
        LoggerConfig rootLogger = config.getLoggerConfig(LogManager.ROOT_LOGGER_NAME);
        rootLogger.removeAppender(appender.getName());
        appender.stop();
        ctx.updateLoggers();
    }

    private static final class CapturingLogAppender extends AbstractAppender {
        final List<String> messages = new CopyOnWriteArrayList<>();

        CapturingLogAppender(String name) {
            super(name, null, PatternLayout.createDefaultLayout(), true, null);
        }

        @Override
        public void append(LogEvent event) {
            if (event != null && event.getMessage() != null) {
                messages.add(event.getMessage().getFormattedMessage());
            }
        }
    }

    /**
     * Stateful in-memory mock SFTP server storing staged files and recording post-commit deletions.
     */
    private static final class InMemorySftpServer {
        private final Map<String, byte[]> files = new LinkedHashMap<>();
        private final List<String> deleted = new ArrayList<>();
        private HrmSftpException connectFailure;

        void stageFile(String name, byte[] content) {
            files.put(name, content.clone());
        }

        void setConnectFailure(HrmSftpException ex) {
            this.connectFailure = ex;
        }

        List<String> remainingFiles() {
            return new ArrayList<>(files.keySet());
        }

        List<String> deletedFiles() {
            return Collections.unmodifiableList(deleted);
        }

        HrmSftpClient createClient() {
            return new HrmSftpClient() {
                private boolean connected;

                @Override
                public void connect(HrmSftpConnectionSpec spec) throws HrmSftpException {
                    if (connectFailure != null) {
                        throw connectFailure;
                    }
                    connected = true;
                }

                @Override
                public List<HrmRemoteFile> listFiles(String remoteDirectory, int maxFiles) throws HrmSftpException {
                    if (!connected) {
                        throw new HrmSftpException(Category.CONNECTION_FAILED, "not connected");
                    }
                    List<HrmRemoteFile> result = new ArrayList<>();
                    for (Map.Entry<String, byte[]> entry : files.entrySet()) {
                        result.add(new HrmRemoteFile(entry.getKey(), entry.getValue().length, 1700000000L));
                        if (result.size() >= maxFiles) {
                            break;
                        }
                    }
                    return result;
                }

                @Override
                public byte[] downloadFile(String remoteDirectory, String filename, int maxBytes)
                        throws HrmSftpException {
                    byte[] data = files.get(filename);
                    if (data == null) {
                        throw new HrmSftpException(Category.DOWNLOAD_FAILED, "missing");
                    }
                    if (data.length > maxBytes) {
                        throw new HrmSftpException(Category.FILE_TOO_LARGE, "too large");
                    }
                    return data.clone();
                }

                @Override
                public void deleteFile(String remoteDirectory, String filename) throws HrmSftpException {
                    if (files.remove(filename) != null) {
                        deleted.add(filename);
                    }
                }

                @Override
                public void close() {
                    connected = false;
                }
            };
        }
    }

    /**
     * Stateful in-memory wiring of the real HRM transport/ingestion/routing services with
     * deterministic in-memory DAO fakes.
     */
    private static final class InMemoryHrmEnvironment {
        final InMemorySftpServer sftpServer = new InMemorySftpServer();
        final HrmSftpConfig config = new HrmSftpConfig();
        final List<HRMDocument> documents = new ArrayList<>();
        final List<HRMDocumentToDemographic> demoLinks = new ArrayList<>();
        final List<HRMDocumentToProvider> providerLinks = new ArrayList<>();
        final List<HRMDocumentSubClass> subClasses = new ArrayList<>();
        final List<HrmPollRun> pollRuns = new ArrayList<>();
        final List<HrmPollItem> pollItems = new ArrayList<>();
        final List<HrmAlertEvent> alerts = new ArrayList<>();
        final HrmSftpPollingOrchestrator orchestrator;

        private final AtomicInteger nextDocId = new AtomicInteger(1000);
        private final AtomicLong nextRunId = new AtomicLong(1);
        private final AtomicLong nextAlertId = new AtomicLong(1);

        InMemoryHrmEnvironment(Path tempDocDir, String aesKeyHex) {
            config.setId(HrmSftpConfig.SINGLETON_ID);
            config.setEnabled(true);
            config.setSftpHost("sftp.fake-hrm.example");
            config.setSftpPort(22);
            config.setSftpUsername("FAKE-CLINIC");
            config.setRemoteDirectory("Test");
            config.setMaxFileSizeBytes(HrmSftpConfig.DEFAULT_MAX_FILE_SIZE_BYTES);
            config.setDeleteRemoteAfterCommit(true);
            config.setOutageAlertThreshold(3);
            config.setDemoMatchingMode(HrmSftpConfig.DEFAULT_DEMO_MATCHING_MODE);

            PlatformTransactionManager txMgr = mock(PlatformTransactionManager.class);
            when(txMgr.getTransaction(any(TransactionDefinition.class))).thenReturn(new SimpleTransactionStatus());

            HRMDocumentDao docDao = mock(HRMDocumentDao.class);
            doAnswer(inv -> {
                HRMDocument d = inv.getArgument(0);
                if (d.getId() == null) {
                    d.setId(nextDocId.getAndIncrement());
                }
                documents.add(d);
                return null;
            }).when(docDao).persist(any(HRMDocument.class));
            when(docDao.find(anyInt())).thenAnswer(inv -> {
                int id = inv.getArgument(0);
                return documents.stream().filter(d -> Objects.equals(d.getId(), id)).findFirst().orElse(null);
            });
            when(docDao.findForUpdate(anyInt())).thenAnswer(inv -> {
                int id = inv.getArgument(0);
                return documents.stream().filter(d -> Objects.equals(d.getId(), id)).findFirst().orElse(null);
            });
            when(docDao.findByHash(anyString())).thenAnswer(inv -> {
                String h = inv.getArgument(0);
                return documents.stream().filter(d -> h.equals(d.getReportHash())).map(HRMDocument::getId).toList();
            });
            when(docDao.findByTransactionFreeHash(anyString())).thenAnswer(inv -> {
                String h = inv.getArgument(0);
                return documents.stream().filter(d -> h.equals(d.getReportLessTransactionInfoHash())).toList();
            });
            when(docDao.findByNonDemographicHash(anyString())).thenAnswer(inv -> {
                String h = inv.getArgument(0);
                return documents.stream().filter(d -> h.equals(d.getReportLessDemographicInfoHash())).toList();
            });
            when(docDao.findRootReportsByNonDemographicHash(anyString())).thenAnswer(inv -> {
                String h = inv.getArgument(0);
                return documents.stream()
                        .filter(d -> h.equals(d.getReportLessDemographicInfoHash()))
                        .filter(d -> d.getParentReport() == null || d.getParentReport() <= 0)
                        .toList();
            });
            when(docDao.findByFacilityReportKey(anyString(), anyString(), any(Date.class))).thenAnswer(inv -> {
                String fac = inv.getArgument(0);
                String num = inv.getArgument(1);
                Date dt = inv.getArgument(2);
                return documents.stream()
                        .filter(d -> fac.equals(d.getSourceFacility())
                                && num.equals(d.getSourceFacilityReportNo())
                                && Objects.equals(dt, d.getReportDate()))
                        .toList();
            });

            HRMDocumentToDemographicDao toDemoDao = mock(HRMDocumentToDemographicDao.class);
            doAnswer(inv -> {
                demoLinks.add(inv.getArgument(0));
                return null;
            }).when(toDemoDao).persist(any(HRMDocumentToDemographic.class));

            HRMDocumentToProviderDao toProvDao = mock(HRMDocumentToProviderDao.class);
            doAnswer(inv -> {
                providerLinks.add(inv.getArgument(0));
                return null;
            }).when(toProvDao).persist(any(HRMDocumentToProvider.class));
            when(toProvDao.findByHrmDocumentId(anyInt())).thenAnswer(inv -> {
                Integer id = inv.getArgument(0);
                return providerLinks.stream().filter(r -> Objects.equals(r.getHrmDocumentId(), id)).toList();
            });
            when(toProvDao.findByHrmDocumentIdAndProviderNoList(anyInt(), anyString())).thenAnswer(inv -> {
                Integer id = inv.getArgument(0);
                String pno = inv.getArgument(1);
                return providerLinks.stream()
                        .filter(r -> Objects.equals(r.getHrmDocumentId(), id) && pno.equals(r.getProviderNo()))
                        .toList();
            });
            when(toProvDao.deleteByHrmDocumentIdAndProviderNo(anyInt(), anyString())).thenAnswer(inv -> {
                Integer id = inv.getArgument(0);
                String pno = inv.getArgument(1);
                int before = providerLinks.size();
                providerLinks.removeIf(r -> Objects.equals(r.getHrmDocumentId(), id) && pno.equals(r.getProviderNo()));
                return before - providerLinks.size();
            });

            HrmReportSubClassAssignmentRepository subClassRepo = mock(HrmReportSubClassAssignmentRepository.class);
            doAnswer(inv -> {
                subClasses.add(inv.getArgument(0));
                return null;
            }).when(subClassRepo).persist(any(HRMDocumentSubClass.class));

            ProviderDao providerDao = mock(ProviderDao.class);
            Provider p1 = new Provider();
            p1.setProviderNo("999100");
            Provider p2 = new Provider();
            p2.setProviderNo("999200");
            Provider np = new Provider();
            np.setProviderNo("999300");
            np.setPractitionerNoType("CNO");
            when(providerDao.getProvidersByPractitionerNo("123456")).thenReturn(List.of(p1));
            when(providerDao.getProvidersByPractitionerNo("654321")).thenReturn(List.of(p2));
            when(providerDao.getProvidersByPractitionerNo("87654321")).thenReturn(List.of(np));

            DemographicDao demoDao = mock(DemographicDao.class);
            Demographic fakePatient = new Demographic();
            fakePatient.setDemographicNo(5001);
            fakePatient.setHin("9999990001");
            fakePatient.setYearOfBirth("1980");
            fakePatient.setMonthOfBirth("04");
            fakePatient.setDateOfBirth("15");
            fakePatient.setSex("F");
            fakePatient.setLastName("FAKE-Patient");
            when(demoDao.searchDemographicByHIN("9999990001")).thenReturn(List.of(fakePatient));

            HrmRoutingService routingService = new HrmRoutingService(
                    docDao, toProvDao, subClassRepo, providerDao, demoDao,
                    mock(DemographicCustDao.class), mock(IncomingLabRulesDao.class), txMgr);

            HrmIngestionPipelineService pipelineService = new HrmIngestionPipelineService(
                    new HrmPayloadDecryptor(),
                    new HrmSchemaValidator(),
                    docDao,
                    toDemoDao,
                    toProvDao,
                    mock(HrmFacilitySubClassRuleRepository.class),
                    mock(HRMCategoryDao.class),
                    routingService,
                    new HrmDocumentStorageHelper(),
                    txMgr,
                    Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC));

            HrmSftpConfigDao configDao = mock(HrmSftpConfigDao.class);
            when(configDao.findSingleton()).thenAnswer(inv -> Optional.of(config));
            when(configDao.findSingletonForUpdate()).thenAnswer(inv -> Optional.of(config));

            HrmPollLockDao lockDao = mock(HrmPollLockDao.class);
            when(lockDao.tryAcquireLease(anyString(), anyString(), any(), anyString())).thenReturn(true);
            when(lockDao.renewLease(anyString(), anyString(), any(), anyString())).thenReturn(true);
            when(lockDao.releaseLease(anyString(), anyString(), any(), anyString())).thenReturn(true);

            HrmPollRunDao runDao = mock(HrmPollRunDao.class);
            doAnswer(inv -> {
                HrmPollRun r = inv.getArgument(0);
                if (r.getId() == null) {
                    r.setId(nextRunId.getAndIncrement());
                }
                pollRuns.add(r);
                return null;
            }).when(runDao).persist(any(HrmPollRun.class));

            HrmPollItemDao itemDao = mock(HrmPollItemDao.class);
            doAnswer(inv -> {
                pollItems.add(inv.getArgument(0));
                return null;
            }).when(itemDao).persist(any(HrmPollItem.class));

            HrmAlertEventDao alertDao = mock(HrmAlertEventDao.class);
            doAnswer(inv -> {
                HrmAlertEvent a = inv.getArgument(0);
                if (a.getId() == null) {
                    a.setId(nextAlertId.getAndIncrement());
                }
                alerts.add(a);
                return null;
            }).when(alertDao).persist(any(HrmAlertEvent.class));

            HrmCredentialVaultService vaultService = mock(HrmCredentialVaultService.class);
            when(vaultService.loadDecryptedCredentials()).thenAnswer(inv -> new HrmDecryptedCredentials(
                    config.getSftpHost(),
                    config.getSftpPort(),
                    config.getSftpUsername(),
                    config.getRemoteDirectory(),
                    config.getMaxFileSizeBytes(),
                    "sftp.fake-hrm.example ssh-ed25519 AAAAFAKEHOSTKEY",
                    "SHA256:FAKEHOSTFINGERPRINT",
                    TEST_EPHEMERAL_SSH_PEM.getBytes(StandardCharsets.UTF_8),
                    null,
                    aesKeyHex,
                    config.isDeleteRemoteAfterCommit(),
                    config.getDemoMatchingMode()));

            HrmSftpClientFactory clientFactory = sftpServer::createClient;
            HrmFeatureAvailability ontarioFeature = mock(HrmFeatureAvailability.class);
            when(ontarioFeature.isOntarioDeployment()).thenReturn(true);

            this.orchestrator = new HrmSftpPollingOrchestrator(
                    ontarioFeature,
                    configDao,
                    lockDao,
                    runDao,
                    itemDao,
                    alertDao,
                    vaultService,
                    pipelineService,
                    clientFactory,
                    mock(SecurityInfoManager.class),
                    txMgr,
                    Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC),
                    "fake-node-1",
                    Duration.ofMinutes(15),
                    100);
        }

        HRMDocument findDocByReportNo(String reportNo) {
            return documents.stream()
                    .filter(d -> reportNo.equals(d.getSourceFacilityReportNo()))
                    .findFirst()
                    .orElse(null);
        }

        List<String> providerNosFor(Integer docId) {
            return providerLinks.stream()
                    .filter(r -> Objects.equals(r.getHrmDocumentId(), docId))
                    .map(HRMDocumentToProvider::getProviderNo)
                    .toList();
        }
    }
}
