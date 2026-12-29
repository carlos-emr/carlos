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

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.jcraft.jsch.JSch;
import com.jcraft.jsch.KeyPair;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.pageUtil.ReadHRMFile;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmConfigUpdateRequest;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmCredentialVaultException;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmCredentialVaultService;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmDecryptedCredentials;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmAlertEventDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollItemDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollLockDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollRunDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmSftpConfigDao;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmIngestionPipelineService;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmSchemaValidationException;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmSchemaValidator;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollLock;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.schedule.HrmSftpPollingBootstrap;
import io.github.carlos_emr.carlos.integration.hrm.schedule.HrmSftpPollingScheduler;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmFeatureAvailability;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmSftpPollingOrchestrator;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpClient;
import io.github.carlos_emr.carlos.integration.hrm.sftp.JschHrmSftpClient;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminConfigViewModel;
import io.github.carlos_emr.carlos.integration.hrm.web.SaveHrmConfigController;
import io.github.carlos_emr.carlos.integration.hrm.web.ViewHrmConfigController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.RandomAccessFile;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.QualifierAnnotationAutowireCandidateResolver;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.ApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Targeted BDD unit tests verifying Track 2 Batch 9d clean-room hardening items:
 * eager Ontario SmartLifecycle polling bootstrap, ReadHRMFile spool/empty-media/enum/size/path
 * hardening, per-run non-reentrant distributed poll leases and credential byte wiping,
 * known_hosts preservation/clearing and SSH passphrase re-validation, finite JAXP XSD limits,
 * PARTIAL poll status allowlisting, and JSP/leftNav hardening invariants.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("Track 2 Batch 9d HRM Clean-Room Hardening BDD Unit Tests")
class HrmBatch9dHardeningUnitTest extends CarlosUnitTestBase {

    private static final String FAKE_AES_HEX = "0123456789abcdef0123456789abcdef";
    private static final String FAKE_PASSPHRASE = "FAKE-passphrase-9d";
    private static String encryptedSshKeyPem;

    @Test
    void hrmClockRemainsAvailableByNameWithoutCompetingForOneIdInjection() throws NoSuchFieldException {
        var beans = new DefaultListableBeanFactory();
        beans.setAutowireCandidateResolver(new QualifierAnnotationAutowireCandidateResolver());
        var reader = new XmlBeanDefinitionReader(beans);
        reader.loadBeanDefinitions(new ClassPathResource("applicationContextOneId.xml"));
        reader.loadBeanDefinitions(new ClassPathResource("applicationContextHrmSftp.xml"));
        reader.loadBeanDefinitions(new ClassPathResource("applicationContextOlis.xml"));

        // The UTC factories can return the same instance. Assert the selected bean names.
        record Consumer(Clock audit, @Qualifier("olisClock") Clock olis) { }
        var selected = new HashSet<String>();
        var audit = new DependencyDescriptor(Consumer.class.getDeclaredField("audit"), true);
        beans.resolveDependency(audit, null, selected, null);
        assertThat(selected).containsExactly("oneIdClock");
        selected.clear();
        var olis = new DependencyDescriptor(Consumer.class.getDeclaredField("olis"), true);
        beans.resolveDependency(olis, null, selected, null);
        assertThat(selected).containsExactly("olisClock");

        assertThat(beans.getBean(Clock.class)).isSameAs(beans.getBean("oneIdClock"));
        assertThat(beans.getBean("hrmClock", Clock.class).getZone()).isEqualTo(ZoneOffset.UTC);
        assertThat(beans.getBeanDefinition("hrmClock").isAutowireCandidate()).isFalse();
    }

    @BeforeAll
    static void initVaultCryptoAndTestKey() throws Exception {
        String key = EncryptionUtils.generateSecretKey();
        CarlosProperties.getInstance().setProperty(EncryptionUtils.SECRET_KEY_ENV_VAR, key);
        EncryptionUtils.prepareSecretKeySpec();

        KeyPair pair = KeyPair.genKeyPair(new JSch(), KeyPair.RSA, 2048);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            pair.writePrivateKey(out, FAKE_PASSPHRASE.getBytes(StandardCharsets.UTF_8));
            encryptedSshKeyPem = out.toString(StandardCharsets.UTF_8);
        } finally {
            pair.dispose();
        }
    }

    @Test
    void shouldStartSchedulerOnOntarioAndStayNoOpOffOntario_inPollingBootstrap() throws Exception {
        // Non-Ontario deployment (BC): zero bean lookups, zero DB work, zero threads.
        ApplicationContext bcCtx = mock(ApplicationContext.class);
        HrmSftpPollingBootstrap bcBootstrap = new HrmSftpPollingBootstrap(new HrmFeatureAvailability(() -> "BC"));
        bcBootstrap.setApplicationContext(bcCtx);
        bcBootstrap.start();
        assertThat(bcBootstrap.isRunning()).isFalse();
        verifyNoInteractions(bcCtx);

        // Ontario deployment (ON): resolves hrmSftpPollingScheduler lazily and starts/stops it cleanly.
        ApplicationContext onCtx = mock(ApplicationContext.class);
        HrmFeatureAvailability onGuard = new HrmFeatureAvailability(() -> "ON");
        HrmSftpPollingOrchestrator orchestrator = mock(HrmSftpPollingOrchestrator.class);
        HrmSftpPollingScheduler scheduler = new HrmSftpPollingScheduler(
                onGuard, orchestrator, Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC));
        when(onCtx.getBean(HrmSftpPollingBootstrap.SCHEDULER_BEAN_NAME, HrmSftpPollingScheduler.class))
                .thenReturn(scheduler);

        HrmSftpPollingBootstrap onBootstrap = new HrmSftpPollingBootstrap(onGuard);
        onBootstrap.setApplicationContext(onCtx);
        try {
            onBootstrap.start();
            assertThat(onBootstrap.isRunning()).isTrue();
            assertThat(scheduler.isRunning()).isTrue();
        } finally {
            onBootstrap.stop();
        }
        assertThat(onBootstrap.isRunning()).isFalse();
        assertThat(scheduler.isRunning()).isFalse();

        // Spring XML retains default-lazy-init="true" and declares eager hrmSftpPollingBootstrap.
        String hrmCtxXml = Files.readString(
                Path.of("src/main/resources/applicationContextHrmSftp.xml"), StandardCharsets.UTF_8);
        assertThat(hrmCtxXml)
                .contains("default-lazy-init=\"true\"")
                .contains("id=\"hrmSftpPollingBootstrap\"")
                .contains("lazy-init=\"false\"");
    }

    @Test
    void shouldKeepPolling_whenTheServerClockIsSetBack() {
        HrmSftpPollingOrchestrator orchestrator = mock(HrmSftpPollingOrchestrator.class);
        when(orchestrator.getActivePollIntervalMinutes()).thenReturn(30);
        AtomicReference<Instant> serverTime = new AtomicReference<>(Instant.parse("2026-12-20T15:00:00Z"));
        Clock clock = mock(Clock.class);
        when(clock.instant()).thenAnswer(ignored -> serverTime.get());
        HrmSftpPollingScheduler scheduler =
                new HrmSftpPollingScheduler(new HrmFeatureAvailability(() -> "ON"), orchestrator, clock);

        scheduler.tick();
        serverTime.set(Instant.parse("2026-12-20T15:29:00Z"));
        scheduler.tick();
        verify(orchestrator, times(1)).runScheduledPoll();

        serverTime.set(Instant.parse("2026-12-18T15:30:00Z"));
        scheduler.tick();
        verify(orchestrator, times(2)).runScheduledPoll();

        // From here the interval counts from the corrected time: no more than one poll in 30 minutes.
        serverTime.set(Instant.parse("2026-12-18T15:59:00Z"));
        scheduler.tick();
        verify(orchestrator, times(2)).runScheduledPoll();
        serverTime.set(Instant.parse("2026-12-18T16:00:00Z"));
        scheduler.tick();
        verify(orchestrator, times(3)).runScheduledPoll();
    }

    @Test
    void shouldHardenSpoolingEmptyMediaEnumStringsNonExistentAndBounds_inReadHrmFile(@TempDir Path tempDir)
            throws Exception {
        Path spoolDir = Files.createDirectories(tempDir.resolve("spool"));

        // 1. Valid binary PDF: enum toString() names and forwarded empty <Media/> -> byte[0]
        byte[] pdfBytes = "%PDF-1.4\n%FAKE-9D\n".getBytes(StandardCharsets.UTF_8);
        Path pdfXml = tempDir.resolve("fake-pdf.xml");
        Files.writeString(pdfXml, buildBinaryReportXml(Base64.getEncoder().encodeToString(pdfBytes)),
                StandardCharsets.UTF_8);
        ReadHRMFile pdfReader = new ReadHRMFile(pdfXml.toString(), spoolDir.toFile());
        assertThat(pdfReader.isUnreadable()).isFalse();
        HashMap<String, String> strings = pdfReader.getReportStrings(0);
        assertThat(strings)
                .containsEntry("format", "BINARY")
                .containsEntry("class", "MEDICAL_RECORDS_REPORT")
                .containsEntry("media", "DOWNLOAD");
        HashMap<String, Object> spooledContent = pdfReader.getReportContent(0);
        assertThat(spooledContent).isNotNull().containsKey("media");
        assertThat((byte[]) spooledContent.get("media")).isEmpty();
        File spooledPdf = pdfReader.getReportMediaFile(0);
        assertThat(spooledPdf).isNotNull().exists();
        assertThat(Files.readAllBytes(spooledPdf.toPath())).isEqualTo(pdfBytes);
        pdfReader.discardMediaFiles();
        assertThat(spooledPdf).doesNotExist();

        // 2. Valid 0-byte <Media></Media>: spool file retained as 0 bytes and media -> byte[0]
        Path emptyMediaXml = tempDir.resolve("fake-empty-media.xml");
        Files.writeString(emptyMediaXml, buildBinaryReportXml(""), StandardCharsets.UTF_8);
        ReadHRMFile emptyMediaReader = new ReadHRMFile(emptyMediaXml.toString(), spoolDir.toFile());
        assertThat(emptyMediaReader.isUnreadable()).isFalse();
        File zeroByteSpool = emptyMediaReader.getReportMediaFile(0);
        assertThat(zeroByteSpool).isNotNull().exists();
        assertThat(zeroByteSpool.length()).isZero();
        assertThat(emptyMediaReader.getReportContent(0)).isNotNull().containsKey("media");
        assertThat((byte[]) emptyMediaReader.getReportContent(0).get("media")).isEmpty();
        emptyMediaReader.discardMediaFiles();
        assertThat(zeroByteSpool).doesNotExist();

        // 3. Truncated XML mid-<Media>: unreadable=true and ZERO temp files leaked in spoolDir
        Path truncatedXml = tempDir.resolve("fake-truncated.xml");
        Files.writeString(truncatedXml,
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                        + "<OmdCds xmlns=\"cds\" xmlns:cdsd=\"cds_dt\"><PatientRecord><ReportsReceived>"
                        + "<Media>Download</Media><Format>Binary</Format>"
                        + "<Content><cdsd:Media>JVBERi0xLjQK",
                StandardCharsets.UTF_8);
        ReadHRMFile truncatedReader = new ReadHRMFile(truncatedXml.toString(), spoolDir.toFile());
        assertThat(truncatedReader.isUnreadable()).isTrue();
        try (var remaining = Files.list(spoolDir)) {
            assertThat(remaining.toList()).isEmpty();
        }

        // 4. Non-existent file keeps isUnreadable() == false
        ReadHRMFile missingReader = new ReadHRMFile(tempDir.resolve("does-not-exist.xml").toString(), spoolDir.toFile());
        assertThat(missingReader.isUnreadable()).isFalse();
        assertThat(missingReader.getReportsReceivedTotal()).isZero();

        // 5. Path traversal rejected via PathValidationUtils -> unreadable=true
        ReadHRMFile traversalReader = new ReadHRMFile(tempDir + "/../outside.xml", spoolDir.toFile());
        assertThat(traversalReader.isUnreadable()).isTrue();

        // 6. Oversized file (> 25 MiB) rejected before reading -> unreadable=true
        Path oversized = tempDir.resolve("fake-oversized.xml");
        try (RandomAccessFile raf = new RandomAccessFile(oversized.toFile(), "rw")) {
            raf.setLength(ReadHRMFile.MAX_HRM_FILE_BYTES + 1L);
        }
        ReadHRMFile oversizedReader = new ReadHRMFile(oversized.toString(), spoolDir.toFile());
        assertThat(oversizedReader.isUnreadable()).isTrue();
    }

    @Test
    void shouldRejectSameNodeActiveLease_inHrmPollLockDao() throws Exception {
        EntityManager em = mock(EntityManager.class);
        HrmPollLockDao dao = new HrmPollLockDao();
        Field emField = dao.getClass().getSuperclass().getDeclaredField("entityManager");
        emField.setAccessible(true);
        emField.set(dao, em);

        Instant now = Instant.parse("2026-12-20T12:00:00Z");
        Query databaseClock = mock(Query.class);
        when(databaseClock.getSingleResult()).thenReturn(now.getEpochSecond());
        when(em.createNativeQuery("SELECT UNIX_TIMESTAMP()")).thenReturn(databaseClock);
        HrmPollLock activeLock = new HrmPollLock();
        activeLock.setLockName(HrmPollLock.DEFAULT_LOCK_NAME);
        activeLock.setOwnerNode("node-same:11111111-1111-1111-1111-111111111111");
        activeLock.setAcquiredAt(now.minusSeconds(30));
        activeLock.setExpiresAt(now.plusSeconds(300));
        when(em.find(HrmPollLock.class, HrmPollLock.DEFAULT_LOCK_NAME, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(activeLock);

        // Even the exact same owner string is rejected while unexpired.
        assertThat(dao.tryAcquireLease(
                HrmPollLock.DEFAULT_LOCK_NAME,
                activeLock.getOwnerNode(),
                Duration.ofMinutes(15),
                "SYSTEM")).isFalse();

        // Once expired, a new per-run lease token acquires cleanly.
        activeLock.setExpiresAt(now.minusSeconds(1));
        assertThat(dao.tryAcquireLease(
                HrmPollLock.DEFAULT_LOCK_NAME,
                "node-same:22222222-2222-2222-2222-222222222222",
                Duration.ofMinutes(15),
                "SYSTEM")).isTrue();
        assertThat(activeLock.getOwnerNode()).isEqualTo("node-same:22222222-2222-2222-2222-222222222222");
    }

    @Test
    void shouldNotStealActiveLeaseOnNtpStepBack_butReclaimFarFutureLease_inHrmPollLockDao() throws Exception {
        EntityManager em = mock(EntityManager.class);
        HrmPollLockDao dao = new HrmPollLockDao();
        Field emField = dao.getClass().getSuperclass().getDeclaredField("entityManager");
        emField.setAccessible(true);
        emField.set(dao, em);

        Instant now = Instant.parse("2026-12-20T12:00:00Z");
        Query databaseClock = mock(Query.class);
        when(databaseClock.getSingleResult()).thenReturn(now.getEpochSecond());
        when(em.createNativeQuery("SELECT UNIX_TIMESTAMP()")).thenReturn(databaseClock);

        // Live 15-minute lease observed after a 2-minute NTP backward step (expires at now + 17m).
        HrmPollLock steppedLock = new HrmPollLock();
        steppedLock.setLockName(HrmPollLock.DEFAULT_LOCK_NAME);
        steppedLock.setOwnerNode("node-a:11111111-1111-1111-1111-111111111111");
        steppedLock.setAcquiredAt(now.plus(Duration.ofMinutes(2)));
        steppedLock.setExpiresAt(now.plus(Duration.ofMinutes(17)));
        when(em.find(HrmPollLock.class, HrmPollLock.DEFAULT_LOCK_NAME, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(steppedLock);

        assertThat(dao.tryAcquireLease(
                HrmPollLock.DEFAULT_LOCK_NAME,
                "node-b:22222222-2222-2222-2222-222222222222",
                Duration.ofMinutes(15),
                "SYSTEM")).isFalse();
        assertThat(steppedLock.getOwnerNode()).isEqualTo("node-a:11111111-1111-1111-1111-111111111111");

        // Genuinely far-future crashed lease (expires 2 hours ahead) is still reclaimed.
        steppedLock.setExpiresAt(now.plus(Duration.ofHours(2)));
        assertThat(dao.tryAcquireLease(
                HrmPollLock.DEFAULT_LOCK_NAME,
                "node-b:22222222-2222-2222-2222-222222222222",
                Duration.ofMinutes(15),
                "SYSTEM")).isTrue();
        assertThat(steppedLock.getOwnerNode()).isEqualTo("node-b:22222222-2222-2222-2222-222222222222");
    }

    @Test
    void shouldWipeIntermediateCredentialByteArraysAndMintUniqueLeaseTokens_inOrchestrator() throws Exception {
        HrmSftpConfig cfg = new HrmSftpConfig();
        cfg.setId(HrmSftpConfig.SINGLETON_ID);
        cfg.setEnabled(true);
        cfg.setSftpHost("sftp.fake.invalid");
        cfg.setSftpPort(22);
        cfg.setSftpUsername("fakeuser");
        cfg.setRemoteDirectory("Test");

        HrmSftpConfigDao configDao = mock(HrmSftpConfigDao.class);
        when(configDao.findSingleton()).thenReturn(Optional.of(cfg));
        when(configDao.findSingletonForUpdate()).thenReturn(Optional.of(cfg));
        when(configDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));

        HrmPollLockDao lockDao = mock(HrmPollLockDao.class);
        when(lockDao.tryAcquireLease(anyString(), anyString(), any(), anyString())).thenReturn(true);
        when(lockDao.releaseLease(anyString(), anyString(), any(), anyString())).thenReturn(true);

        HrmPollRunDao runDao = mock(HrmPollRunDao.class);
        when(runDao.findById(any())).thenReturn(Optional.empty());

        HrmSftpClient sftpClient = mock(HrmSftpClient.class);
        when(sftpClient.listFiles(anyString(), anyInt())).thenReturn(List.of());

        byte[] capturedKeyCopy = "TEST-ONLY-EPHEMERAL-PRIVATE-KEY".getBytes(StandardCharsets.UTF_8);
        byte[] capturedPassCopy = "TEST-ONLY-EPHEMERAL-PASSPHRASE".getBytes(StandardCharsets.UTF_8);
        HrmDecryptedCredentials spyCreds = mock(HrmDecryptedCredentials.class);
        when(spyCreds.getSftpHost()).thenReturn("sftp.fake.invalid");
        when(spyCreds.getSftpPort()).thenReturn(22);
        when(spyCreds.getSftpUsername()).thenReturn("fakeuser");
        when(spyCreds.getRemoteDirectory()).thenReturn("Test");
        when(spyCreds.getKnownHostsEntry()).thenReturn("sftp.fake.invalid ssh-ed25519 AAAAFAKE");
        when(spyCreds.getAesDecryptionKeyHex()).thenReturn(FAKE_AES_HEX);
        when(spyCreds.getMaxFileSizeBytes()).thenReturn(HrmSftpConfig.DEFAULT_MAX_FILE_SIZE_BYTES);
        when(spyCreds.copySshPrivateKeyBytes()).thenReturn(capturedKeyCopy);
        when(spyCreds.copySshPassphraseBytes()).thenReturn(capturedPassCopy);

        HrmCredentialVaultService vaultService = mock(HrmCredentialVaultService.class);
        when(vaultService.loadDecryptedCredentials()).thenReturn(spyCreds);

        PlatformTransactionManager txMgr = mock(PlatformTransactionManager.class);
        when(txMgr.getTransaction(any(TransactionDefinition.class))).thenReturn(new SimpleTransactionStatus());

        HrmSftpPollingOrchestrator orchestrator = new HrmSftpPollingOrchestrator(
                new HrmFeatureAvailability(() -> "ON"),
                configDao,
                lockDao,
                runDao,
                mock(HrmPollItemDao.class),
                mock(HrmAlertEventDao.class),
                vaultService,
                mock(HrmIngestionPipelineService.class),
                () -> sftpClient,
                mock(SecurityInfoManager.class),
                txMgr,
                Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC),
                "node-alpha",
                Duration.ofMinutes(15),
                100);

        orchestrator.runScheduledPoll();
        orchestrator.runScheduledPoll();

        // Intermediate byte[] copies returned by HrmDecryptedCredentials must be zeroed immediately.
        assertThat(capturedKeyCopy).containsOnly((byte) 0);
        assertThat(capturedPassCopy).containsOnly((byte) 0);

        ArgumentCaptor<String> tokens = ArgumentCaptor.forClass(String.class);
        verify(lockDao, org.mockito.Mockito.times(2))
                .tryAcquireLease(eq(HrmPollLock.DEFAULT_LOCK_NAME), tokens.capture(), any(), eq("SYSTEM"));
        List<String> captured = tokens.getAllValues();
        assertThat(captured).hasSize(2);
        assertThat(captured.get(0)).startsWith("node-alpha:");
        assertThat(captured.get(1)).startsWith("node-alpha:");
        assertThat(captured.get(0)).isNotEqualTo(captured.get(1));
    }

    @Test
    void shouldPreserveOrClearKnownHostsAndRevalidateStoredKeyOnPassphraseChange_inVaultAndAction() throws Exception {
        AtomicReference<HrmSftpConfig> stored = new AtomicReference<>();
        HrmSftpConfigDao configDao = mock(HrmSftpConfigDao.class);
        when(configDao.findSingleton()).thenAnswer(inv -> Optional.ofNullable(stored.get()));
        when(configDao.findSingletonForUpdate()).thenAnswer(inv -> Optional.ofNullable(stored.get()));
        when(configDao.saveOrUpdate(any(HrmSftpConfig.class))).thenAnswer(inv -> {
            HrmSftpConfig c = inv.getArgument(0);
            stored.set(c);
            return c;
        });

        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        HrmCredentialVaultService vault = new HrmCredentialVaultService(
                configDao, mock(HrmPollItemDao.class), sec, Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC));

        // Initial save with known_hosts + passphrase-encrypted SSH key
        HrmConfigUpdateRequest initial = baseUpdateRequest();
        initial.setKnownHostsEntry("sftp.fake.invalid ssh-ed25519 AAAAFAKEHOSTKEY");
        initial.setSshPrivateKeyPem(encryptedSshKeyPem);
        initial.setSshPassphrase(FAKE_PASSPHRASE);
        initial.setAesDecryptionKeyHex(FAKE_AES_HEX);
        initial.setEnabled(true);
        vault.saveConfigInternal(initial, "999998");
        assertThat(stored.get().getKnownHostsEntry()).isEqualTo("sftp.fake.invalid ssh-ed25519 AAAAFAKEHOSTKEY");

        // Blank knownHostsEntry without clearKnownHosts preserves stored known_hosts_entry
        HrmConfigUpdateRequest blankKnownHosts = baseUpdateRequest();
        blankKnownHosts.setKnownHostsEntry("   ");
        blankKnownHosts.setClearKnownHosts(false);
        blankKnownHosts.setEnabled(true);
        vault.saveConfigInternal(blankKnownHosts, "999998");
        assertThat(stored.get().getKnownHostsEntry()).isEqualTo("sftp.fake.invalid ssh-ed25519 AAAAFAKEHOSTKEY");

        // Clearing passphrase without re-uploading PEM rejects stored encrypted SSH key
        HrmConfigUpdateRequest clearPass = baseUpdateRequest();
        clearPass.setClearSshPassphrase(true);
        assertThatThrownBy(() -> vault.saveConfigInternal(clearPass, "999998"))
                .isInstanceOf(HrmCredentialVaultException.class)
                .hasMessageContaining("passphrase");

        // Changing to wrong passphrase without re-uploading PEM also rejects stored encrypted SSH key
        HrmConfigUpdateRequest wrongPass = baseUpdateRequest();
        wrongPass.setSshPassphrase("WRONG-PASSPHRASE");
        assertThatThrownBy(() -> vault.saveConfigInternal(wrongPass, "999998"))
                .isInstanceOf(HrmCredentialVaultException.class)
                .hasMessageContaining("passphrase");

        // Explicit clearKnownHosts=true clears stored known_hosts_entry
        HrmConfigUpdateRequest clearKnownHosts = baseUpdateRequest();
        clearKnownHosts.setClearKnownHosts(true);
        clearKnownHosts.setHostKeyFingerprint(
                JschHrmSftpClient.computeSha256Fingerprint("FAKE server key".getBytes(StandardCharsets.UTF_8)));
        clearKnownHosts.setEnabled(true);
        vault.saveConfigInternal(clearKnownHosts, "999998");
        assertThat(stored.get().getKnownHostsEntry()).isNull();

        // SaveHrmConfigController binds clearKnownHosts=true cleanly
        registerMock(OscarLogDao.class, mock(OscarLogDao.class));
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        loggedInInfo.setLoggedInProvider(provider);
        when(sec.hasPrivilege(loggedInInfo, "_hrm.administrator", "w", null)).thenReturn(true);

        HrmCredentialVaultService mockVault = mock(HrmCredentialVaultService.class);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/admin/SaveHrmConfig");
        req.getSession(true).setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);
        req.setParameter("sftpHost", "sftp.fake.invalid");
        req.setParameter("sftpPort", "22");
        req.setParameter("clearKnownHosts", "true");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        try (MockedStatic<CurrentRequest> ctxMock = mockStatic(CurrentRequest.class)) {
            ctxMock.when(CurrentRequest::getRequest).thenReturn(req);
            ctxMock.when(CurrentRequest::getResponse).thenReturn(resp);
            SaveHrmConfigController action = newController(SaveHrmConfigController.class,
                    sec, new HrmFeatureAvailability(() -> "ON"), mockVault);
            action.execute();
        }

        ArgumentCaptor<HrmConfigUpdateRequest> reqCaptor = ArgumentCaptor.forClass(HrmConfigUpdateRequest.class);
        verify(mockVault).saveConfig(eq(loggedInInfo), reqCaptor.capture());
        assertThat(reqCaptor.getValue().isClearKnownHosts()).isTrue();
    }

    @Test
    void shouldRejectExcessiveElementDepth_inHrmSchemaValidator() {
        HrmSchemaValidator validator = new HrmSchemaValidator();
        StringBuilder deepXml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
        for (int i = 0; i < 120; i++) {
            deepXml.append("<n").append(i).append(">");
        }
        deepXml.append("FAKE");
        for (int i = 119; i >= 0; i--) {
            deepXml.append("</n").append(i).append(">");
        }
        assertThatThrownBy(() -> validator.validate(deepXml.toString().getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(HrmSchemaValidationException.class);
    }

    @Test
    void shouldAcceptPartialPollStatusAndHardenAdminJspAndLeftNav_inAdminUi() throws Exception {
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        loggedInInfo.setLoggedInProvider(provider);
        when(sec.hasPrivilege(loggedInInfo, "_hrm.administrator", "r", null)).thenReturn(true);
        when(sec.hasPrivilege(loggedInInfo, "_hrm.administrator", "w", null)).thenReturn(true);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/admin/ViewHrmConfig");
        req.getSession(true).setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);
        req.setParameter("outcome", "POLL_COMPLETED");
        req.setParameter("pollStatus", "PARTIAL");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        try (MockedStatic<CurrentRequest> ctxMock = mockStatic(CurrentRequest.class)) {
            ctxMock.when(CurrentRequest::getRequest).thenReturn(req);
            ctxMock.when(CurrentRequest::getResponse).thenReturn(resp);
            ViewHrmConfigController action = newController(ViewHrmConfigController.class,
                    sec, new HrmFeatureAvailability(() -> "ON"), mock(HrmPollRunDao.class), mock(HrmAlertEventDao.class));
            assertThat(action.execute()).isEqualTo("success");
        }

        HrmAdminConfigViewModel vm = (HrmAdminConfigViewModel) req.getAttribute(ViewHrmConfigController.VIEW_MODEL_ATTR);
        assertThat(vm).isNotNull();
        assertThat(vm.pollStatusCode()).isEqualTo("PARTIAL");

        // Verify JSP hardening invariants
        String adminConfigJsp = Files.readString(
                Path.of("src/main/webapp/WEB-INF/jsp/hospitalReportManager/adminHrmConfig.jsp"),
                StandardCharsets.UTF_8);
        assertThat(adminConfigJsp)
                .contains("min=\"1048576\" max=\"26214400\"")
                .contains("name=\"clearKnownHosts\"");

        String leftNavJspf = Files.readString(
                Path.of("src/main/webapp/WEB-INF/jsp/administration/leftNav.jspf"),
                StandardCharsets.UTF_8);
        assertThat(leftNavJspf)
                .doesNotContain("objectName=\"_admin.hrm,_hrm.administrator\"")
                .contains("objectName=\"_admin.hrm\"")
                .contains("objectName=\"_hrm.administrator\"")
                .contains("${carlos:forHtmlAttribute(ctx)}/admin/ViewHrmConfig")
                .contains("${carlos:forHtmlAttribute(ctx)}/admin/ViewHrmCategories");
    }

    private static HrmConfigUpdateRequest baseUpdateRequest() {
        HrmConfigUpdateRequest req = new HrmConfigUpdateRequest();
        req.setSftpHost("sftp.fake.invalid");
        req.setSftpPort(22);
        req.setSftpUsername("fakeuser");
        req.setRemoteDirectory("Test");
        req.setPollIntervalMinutes(30);
        req.setMaxFileSizeBytes(HrmSftpConfig.DEFAULT_MAX_FILE_SIZE_BYTES);
        req.setOutageAlertThreshold(3);
        req.setDemoMatchingMode("FOUR_WAY");
        req.setDeleteRemoteAfterCommit(true);
        return req;
    }

    private static String buildBinaryReportXml(String base64Media) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<OmdCds xmlns=\"cds\" xmlns:cdsd=\"cds_dt\">\n"
                + "  <PatientRecord>\n"
                + "    <Demographics>\n"
                + "      <Names><cdsd:LegalName namePurpose=\"L\">"
                + "<cdsd:FirstName><cdsd:Part>FAKE-Pat</cdsd:Part><cdsd:PartType>GIV</cdsd:PartType></cdsd:FirstName>"
                + "<cdsd:LastName><cdsd:Part>FAKE-9D</cdsd:Part><cdsd:PartType>FAMC</cdsd:PartType></cdsd:LastName>"
                + "</cdsd:LegalName></Names>\n"
                + "      <DateOfBirth><cdsd:FullDate>1980-01-02</cdsd:FullDate></DateOfBirth>\n"
                + "      <Gender>M</Gender>\n"
                + "      <UniqueVendorIdSequence>1</UniqueVendorIdSequence>\n"
                + "      <PersonStatusCode>A</PersonStatusCode>\n"
                + "    </Demographics>\n"
                + "    <ReportsReceived>\n"
                + "      <Media>Download</Media>\n"
                + "      <Format>Binary</Format>\n"
                + "      <FileExtensionAndVersion>.pdf</FileExtensionAndVersion>\n"
                + "      <Content><cdsd:Media>" + base64Media + "</cdsd:Media></Content>\n"
                + "      <Class>Medical Records Report</Class>\n"
                + "      <SubClass>Discharge Summary</SubClass>\n"
                + "      <EventDateTime><cdsd:FullDate>2026-12-01</cdsd:FullDate></EventDateTime>\n"
                + "      <ReceivedDateTime><cdsd:FullDate>2026-12-02</cdsd:FullDate></ReceivedDateTime>\n"
                + "      <SendingFacility>FAKE</SendingFacility>\n"
                + "      <SendingFacilityReportNumber>FAKE-9D-1</SendingFacilityReportNumber>\n"
                + "      <ResultStatus>S</ResultStatus>\n"
                + "    </ReportsReceived>\n"
                + "    <TransactionInformation>\n"
                + "      <MessageUniqueID>FAKE-TX-9D-1</MessageUniqueID>\n"
                + "      <DeliverToUserID>N12345678</DeliverToUserID>\n"
                + "      <Provider><cdsd:FirstName>FAKE-Clin</cdsd:FirstName><cdsd:LastName>FAKE-Prov</cdsd:LastName></Provider>\n"
                + "    </TransactionInformation>\n"
                + "  </PatientRecord>\n"
                + "</OmdCds>\n";
    }
}
