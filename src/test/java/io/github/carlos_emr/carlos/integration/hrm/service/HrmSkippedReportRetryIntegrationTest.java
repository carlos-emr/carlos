/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.hrm.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.jcraft.jsch.JSch;
import com.jcraft.jsch.KeyPair;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmConfigUpdateRequest;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmCredentialVaultService;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmVaultStatus;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmAlertEventDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollItemDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollLockDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollRunDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmSftpConfigDao;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmIngestionPipelineService;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmIngestionResult;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmAlertEvent;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollItem;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollItem.Outcome;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun.RunStatus;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmRemoteFile;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmRemoteFilenameValidator;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpClient;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManagerFactory;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Polls a pretend hospital server with the real poll history, credential vault and skip list, to show
 * when a report that could not be processed is fetched again.
 */
@Tag("integration")
@Tag("hrm")
@DisplayName("HRM reports skipped by polling")
class HrmSkippedReportRetryIntegrationTest {

    private static final String WRONG_KEY = "0123456789abcdef0123456789abcde0";
    private static final String RIGHT_KEY = "0123456789abcdef0123456789abcdef";
    private static final String UNREADABLE = "FAKE unreadable";
    private static String sshPrivateKeyPem;

    /** File name to content, as the hospital server holds them. */
    private final Map<String, String> server = new TreeMap<>();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-24T12:00:00Z"), ZoneOffset.UTC);

    private IsolatedJpaTestDatabase database;
    private LocalContainerEntityManagerFactoryBean factoryBean;
    private TransactionTemplate transaction;
    private HrmSftpConfigDao configDao;
    private HrmCredentialVaultService vault;
    private HrmSftpPollingOrchestrator orchestrator;
    private LoggedInInfo admin;
    private Runnable duringNextFile = () -> { };

    @BeforeAll
    static void createKeys() throws Exception {
        CarlosProperties.getInstance().setProperty(
                EncryptionUtils.SECRET_KEY_ENV_VAR, EncryptionUtils.generateSecretKey());
        EncryptionUtils.prepareSecretKeySpec();
        KeyPair pair = KeyPair.genKeyPair(new JSch(), KeyPair.RSA, 2048);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            pair.writePrivateKey(out);
            sshPrivateKeyPem = out.toString(StandardCharsets.UTF_8);
        } finally {
            pair.dispose();
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        database = new IsolatedJpaTestDatabase("hrm_skipped");
        factoryBean = new LocalContainerEntityManagerFactoryBean();
        factoryBean.setDataSource(database.dataSource());
        factoryBean.setManagedTypes(PersistenceManagedTypes.of(HrmSftpConfig.class.getName(),
                HrmPollRun.class.getName(), HrmPollItem.class.getName(), HrmAlertEvent.class.getName()));
        factoryBean.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factoryBean.setJpaPropertyMap(database.jpaProperties());
        factoryBean.afterPropertiesSet();
        EntityManagerFactory factory = factoryBean.getObject();
        JpaTransactionManager transactions = new JpaTransactionManager(factory);
        transaction = new TransactionTemplate(transactions);

        configDao = bind(new HrmSftpConfigDao(), factory);
        HrmPollItemDao itemDao = bind(new HrmPollItemDao(), factory);
        HrmPollLockDao lockDao = mock(HrmPollLockDao.class);
        when(lockDao.tryAcquireLease(anyString(), anyString(), any(), any(), anyString())).thenReturn(true);
        when(lockDao.renewLease(anyString(), anyString(), any(), any(), anyString())).thenReturn(true);

        admin = mock(LoggedInInfo.class);
        when(admin.getLoggedInProviderNo()).thenReturn("999998");
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(admin), eq("_admin.hrm"), eq("w"), isNull())).thenReturn(true);

        vault = new HrmCredentialVaultService(configDao, itemDao, security, clock);
        orchestrator = new HrmSftpPollingOrchestrator(new HrmFeatureAvailability(() -> "ON"), configDao, lockDao,
                bind(new HrmPollRunDao(), factory), itemDao, bind(new HrmAlertEventDao(), factory), vault,
                readsOnlyWithTheRightKey(), this::connection, security, transactions, clock,
                "test-node", Duration.ofMinutes(15), 100);
        saveKey(WRONG_KEY);
    }

    @AfterEach
    void tearDown() throws Exception {
        factoryBean.destroy();
        database.close();
    }

    @Test
    @DisplayName("reports that failed to decrypt are fetched by the first poll after the key is replaced")
    void shouldFetchReportsThatFailedToDecrypt_afterANewKeyIsSaved() {
        server.put("report_1.enc", "FAKE report 1");
        server.put("report_2.enc", "FAKE report 2");

        assertThat(orchestrator.runScheduledPoll().getFilesFailed()).isEqualTo(2);
        saveKey(null);
        assertThat(orchestrator.runScheduledPoll().getFilesDiscovered())
                .as("an unreadable file is not fetched at every poll").isZero();
        assertThat(status().skippedFileCount()).isEqualTo(2);

        saveKey(RIGHT_KEY);

        HrmPollRun run = orchestrator.runScheduledPoll();
        assertThat(run.getFilesIngested()).isEqualTo(2);
        assertThat(server).isEmpty();
        assertThat(status().skippedFileCount()).isZero();
    }

    @Test
    @DisplayName("the administrator can have skipped reports fetched once more")
    void shouldFetchSkippedReportsOnceMore_whenTheAdministratorAsks() {
        saveKey(RIGHT_KEY);
        server.put("report_1.enc", UNREADABLE);
        server.put("report_2.enc", UNREADABLE);
        orchestrator.runScheduledPoll();
        // The hospital replaces one file by a complete one under the same name.
        server.put("report_1.enc", "FAKE report 1");
        assertThat(orchestrator.runScheduledPoll().getFilesDiscovered()).isZero();

        HrmPollRun retry = retrySkippedFiles();

        assertThat(retry.getFilesIngested()).isEqualTo(1);
        assertThat(retry.getFilesFailed()).isEqualTo(1);
        assertThat(server).containsOnlyKeys("report_2.enc");
        assertThat(status().skippedFileCount()).isEqualTo(1);
        assertThat(orchestrator.runScheduledPoll().getFilesDiscovered())
                .as("a file that fails again is skipped again").isZero();
        assertThat(retrySkippedFiles().getFilesDiscovered()).as("it can be retried again").isEqualTo(1);
    }

    @Test
    @DisplayName("a key replaced while a poll still uses the old one leaves no report behind")
    void shouldFetchReportsOfARunningPoll_whenTheKeyIsReplacedMeanwhile() {
        server.put("report_1.enc", "FAKE report 1");
        server.put("report_2.enc", "FAKE report 2");
        duringNextFile = () -> saveKey(RIGHT_KEY);

        assertThat(orchestrator.runScheduledPoll().getFilesFailed()).isEqualTo(2);

        assertThat(orchestrator.runScheduledPoll().getFilesIngested()).isEqualTo(2);
        assertThat(server).isEmpty();
    }

    @Test
    @DisplayName("a poll in which every report failed is not recorded as a success")
    void shouldCountAFailure_whenEveryReportFailed() {
        server.put("report_1.enc", "FAKE report 1");

        HrmPollRun run = orchestrator.runScheduledPoll();

        assertThat(run.getStatus()).isEqualTo(RunStatus.FAILED.name());
        assertThat(status().consecutiveFailureCount()).isEqualTo(1);
        assertThat(status().lastSuccessAt()).isNull();
        assertThat(status().lastFailureAt()).isNotNull();
    }

    private HrmPollRun retrySkippedFiles() {
        try (MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
            return orchestrator.retrySkippedFiles(admin);
        }
    }

    private HrmVaultStatus status() {
        return transaction.execute(ignored -> vault.getStatus());
    }

    private void saveKey(String aesKey) {
        HrmConfigUpdateRequest request = new HrmConfigUpdateRequest();
        request.setEnabled(true);
        request.setSftpHost("sftp.fake.invalid");
        request.setSftpUsername("FAKE-USER");
        request.setKnownHostsEntry("sftp.fake.invalid ssh-ed25519 AAAAFAKEHOSTKEY");
        request.setSshPrivateKeyPem(sshPrivateKeyPem);
        request.setAesDecryptionKeyHex(aesKey);
        transaction.executeWithoutResult(ignored -> vault.saveConfigInternal(request, "999998"));
    }

    /** Lists files as the real client does: a skipped file name is passed over before the limit applies. */
    private HrmSftpClient connection() {
        HrmSftpClient client = mock(HrmSftpClient.class);
        try {
            when(client.listFiles(anyString(), anyInt())).thenAnswer(call -> listing(Set.of()));
            when(client.listFiles(anyString(), anyInt(), any())).thenAnswer(call -> listing(call.getArgument(2)));
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
        return client;
    }

    private List<HrmRemoteFile> listing(Set<String> skipped) {
        return server.keySet().stream()
                .filter(name -> !skipped.contains(HrmRemoteFilenameValidator.sha256Hex(name)))
                .map(name -> new HrmRemoteFile(name, 64, 1_700_000_000L)).toList();
    }

    /** Stands for decryption and storage: only the right key opens a file, and a stored file leaves the server. */
    private HrmIngestionPipelineService readsOnlyWithTheRightKey() {
        HrmIngestionPipelineService pipeline = mock(HrmIngestionPipelineService.class);
        when(pipeline.ingestRemoteFile(any(), anyString(), any(), anyString(), anyInt(), anyBoolean(), any()))
                .thenAnswer(call -> {
                    Runnable meanwhile = duringNextFile;
                    duringNextFile = () -> { };
                    meanwhile.run();
                    HrmRemoteFile file = call.getArgument(2);
                    String nameHash = HrmRemoteFilenameValidator.sha256Hex(file.filename());
                    if (!RIGHT_KEY.equals(call.getArgument(3))) {
                        return new HrmIngestionResult(
                                Outcome.DECRYPT_FAILED, null, null, nameHash, null, false, "BAD_PADDING_OR_KEY");
                    }
                    if (UNREADABLE.equals(server.get(file.filename()))) {
                        return new HrmIngestionResult(
                                Outcome.SCHEMA_INVALID, null, null, nameHash, null, false, "SCHEMA_INVALID");
                    }
                    server.remove(file.filename());
                    return new HrmIngestionResult(
                            Outcome.INGESTED, Outcome.INGESTED, 1, nameHash, "a".repeat(64), true, null);
                });
        return pipeline;
    }

    private static <T extends AbstractDaoImpl<?>> T bind(T dao, EntityManagerFactory factory) {
        ReflectionTestUtils.setField(dao, "entityManager", SharedEntityManagerCreator.createSharedEntityManager(factory));
        return dao;
    }
}
