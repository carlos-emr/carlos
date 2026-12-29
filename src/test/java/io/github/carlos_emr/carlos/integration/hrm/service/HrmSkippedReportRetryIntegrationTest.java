/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.hrm.service;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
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
import static org.mockito.Mockito.when;

import com.jcraft.jsch.JSch;
import com.jcraft.jsch.KeyPair;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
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
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollLock;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun.RunStatus;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmRemoteFile;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmRemoteFilenameValidator;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpClient;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpException;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminConfigViewModel;
import io.github.carlos_emr.carlos.integration.hrm.web.ViewHrmConfigController;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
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

    private static final String WRONG_KEY = HexFormat.of().formatHex(new SecureRandom().generateSeed(16));
    private static final String RIGHT_KEY = HexFormat.of().formatHex(new SecureRandom().generateSeed(16));
    private static final String UNREADABLE = "FAKE unreadable";
    private static final int FILES_PER_POLL = 100;
    private static String sshPrivateKeyPem;

    private static final String NOT_STORED = "FAKE database down";
    private static final String TOO_MUCH_MEMORY = "FAKE too much memory";
    private static final String NOT_UTF8 = "FAKE windows-1252";
    private static final int MEGABYTE = 1024 * 1024;

    /** File name to content, as the hospital server holds them. */
    private final Map<String, String> server = new TreeMap<>();
    /** Files that the server lists with a size and time of their own. */
    private final Map<String, HrmRemoteFile> listed = new HashMap<>();
    private Instant time = Instant.parse("2026-12-24T12:00:00Z");
    private final Clock clock = new Clock() {
        @Override
        public Instant instant() {
            return time;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    };

    private IsolatedJpaTestDatabase database;
    private LocalContainerEntityManagerFactoryBean factoryBean;
    private TransactionTemplate transaction;
    private EntityManager entities;
    private HrmSftpConfigDao configDao;
    private HrmAlertEventDao alertDao;
    private HrmPollRunDao runDao;
    private HrmCredentialVaultService vault;
    private HrmSftpPollingOrchestrator orchestrator;
    private LoggedInInfo admin;
    private LoggedInInfo provider;
    private Runnable duringNextFile = () -> { };
    private int maximumSize = 25 * MEGABYTE;
    private boolean deleteRemote = true;
    /** Why the server cannot be reached, or null. */
    private HrmSftpException.Category unreachable;
    /** What the server answers when CARLOS deletes a file. */
    private boolean refusesToDelete;
    private int refusedDeletes;
    /** The contents fetched so far, in order. */
    private final List<String> fetched = new ArrayList<>();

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
                HrmPollRun.class.getName(), HrmPollItem.class.getName(), HrmAlertEvent.class.getName(),
                HrmPollLock.class.getName()));
        factoryBean.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factoryBean.setJpaPropertyMap(database.jpaProperties());
        factoryBean.afterPropertiesSet();
        EntityManagerFactory factory = factoryBean.getObject();
        JpaTransactionManager transactions = new JpaTransactionManager(factory);
        transaction = new TransactionTemplate(transactions);

        configDao = bind(new HrmSftpConfigDao(), factory);
        HrmPollItemDao itemDao = bind(new HrmPollItemDao(), factory);
        HrmPollLockDao lockDao = bind(new HrmPollLockDao(), factory);
        entities = SharedEntityManagerCreator.createSharedEntityManager(factory);

        admin = mock(LoggedInInfo.class);
        when(admin.getLoggedInProviderNo()).thenReturn("999998");
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(admin), eq("_admin.hrm"), eq("w"), isNull())).thenReturn(true);
        when(security.hasPrivilege(eq(admin), eq("_hrm"), eq("r"), isNull())).thenReturn(true);
        provider = mock(LoggedInInfo.class);
        when(provider.getLoggedInProviderNo()).thenReturn("999997");
        when(security.hasPrivilege(eq(provider), eq("_hrm"), eq("r"), isNull())).thenReturn(true);

        alertDao = bind(new HrmAlertEventDao(), factory);
        runDao = bind(new HrmPollRunDao(), factory);
        vault = new HrmCredentialVaultService(configDao, itemDao, security, clock);
        orchestrator = new HrmSftpPollingOrchestrator(new HrmFeatureAvailability(() -> "ON"), configDao, lockDao,
                runDao, itemDao, alertDao, vault,
                readsOnlyWithTheRightKey(), this::connection, security, transactions, clock,
                "test-node", Duration.ofMinutes(15), FILES_PER_POLL);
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

    @Test
    @DisplayName("each file that is not fetched because of its size or name raises one alert")
    void shouldRaiseOneAlert_forEachRefusedFile() {
        saveKey(RIGHT_KEY);
        server.put("report_1.enc", "FAKE report 1");
        list("large.enc", "FAKE report 2", 30L * MEGABYTE, 1_700_000_000L);
        server.put("FAKE*name.enc", "FAKE report 3");

        assertThat(orchestrator.runScheduledPoll().getStatus()).isEqualTo(RunStatus.PARTIAL.name());
        assertThat(orchestrator.runScheduledPoll().getFilesDiscovered()).isZero();

        assertThat(openAlerts()).extracting(HrmAlertEvent::getAlertType).containsExactly("FILE_REFUSED", "FILE_REFUSED");
        assertThat(openAlerts()).extracting(HrmAlertEvent::getMessage)
                .anyMatch(text -> text.contains("maximum file size"))
                .anyMatch(text -> text.contains("file name"))
                .noneMatch(text -> text.contains(".enc"));
        assertThat(status().skippedFileCount()).as("offered for another try").isEqualTo(2);
    }

    @Test
    void shouldFetchALargeReport_afterTheMaximumSizeIsRaised() {
        maximumSize = MEGABYTE;
        saveKey(RIGHT_KEY);
        list("large.enc", "FAKE report 1", 2L * MEGABYTE, 1_700_000_000L);
        server.put("report_2.enc", UNREADABLE);
        assertThat(orchestrator.runScheduledPoll().getFilesFailed()).isEqualTo(2);

        saveKey(null);
        assertThat(orchestrator.runScheduledPoll().getFilesDiscovered()).as("same maximum").isZero();
        maximumSize = 25 * MEGABYTE;
        saveKey(null);

        HrmPollRun run = orchestrator.runScheduledPoll();
        assertThat(run.getFilesIngested()).isEqualTo(1);
        assertThat(run.getFilesFailed()).as("a file refused for another reason stays skipped").isZero();
    }

    @Test
    void shouldFetchALargeReport_whenTheMaximumIsRaisedDuringAPoll() {
        maximumSize = MEGABYTE;
        saveKey(RIGHT_KEY);
        list("large.enc", "FAKE report 1", 2L * MEGABYTE, 1_700_000_000L);
        duringNextFile = () -> {
            maximumSize = 25 * MEGABYTE;
            saveKey(null);
        };

        assertThat(orchestrator.runScheduledPoll().getFilesFailed()).isEqualTo(1);

        assertThat(orchestrator.runScheduledPoll().getFilesIngested()).isEqualTo(1);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"longer, 900, 1700000000", "as long but newer, 800, 1700003600"})
    @DisplayName("with files left on the server, a corrected report under the same name is fetched once")
    void shouldFetchACorrectedReport_sentUnderTheSameName(String correction, long size, long modified) {
        deleteRemote = false;
        saveKey(RIGHT_KEY);
        list("report_1.enc", "FAKE report 1", 800, 1_700_000_000L);
        assertThat(orchestrator.runScheduledPoll().getFilesIngested()).isEqualTo(1);
        assertThat(orchestrator.runScheduledPoll().getFilesDiscovered()).as("unchanged file").isZero();

        list("report_1.enc", "FAKE report 1, corrected", size, modified);

        assertThat(orchestrator.runScheduledPoll().getFilesIngested()).as(correction).isEqualTo(1);
        assertThat(orchestrator.runScheduledPoll().getFilesDiscovered()).as("fetched once").isZero();
    }

    @Test
    @DisplayName("files fetched before size and time were recorded are not all fetched again")
    void shouldKeepSkippingByName_whenSizeAndTimeWereNotRecorded() {
        deleteRemote = false;
        saveKey(RIGHT_KEY);
        list("report_1.enc", "FAKE report 1", 800, 1_700_000_000L);
        orchestrator.runScheduledPoll();
        transaction.executeWithoutResult(ignored -> SharedEntityManagerCreator
                .createSharedEntityManager(factoryBean.getObject())
                .createQuery("UPDATE HrmPollItem i SET i.remoteSizeBytes = NULL, i.remoteModifiedEpochSeconds = NULL")
                .executeUpdate());

        assertThat(orchestrator.runScheduledPoll().getFilesDiscovered()).isZero();
    }

    @Test
    void shouldFetchAReplacedFile_whichCouldNotBeReadBefore() {
        saveKey(RIGHT_KEY);
        list("report_1.enc", UNREADABLE, 400, 1_700_000_000L);
        orchestrator.runScheduledPoll();
        assertThat(status().skippedFileCount()).isEqualTo(1);

        list("report_1.enc", "FAKE report 1", 800, 1_700_000_060L);

        assertThat(orchestrator.runScheduledPoll().getFilesIngested()).isEqualTo(1);
        assertThat(status().skippedFileCount()).as("nothing is skipped any more").isZero();
    }

    @Test
    @DisplayName("a hospital that never sends UTF-8 does not fill the alert list")
    void shouldTellOnceUntilAcknowledged_thatReportsWereConverted() {
        saveKey(RIGHT_KEY);
        server.put("report_1.enc", NOT_UTF8);
        server.put("report_2.enc", NOT_UTF8);
        orchestrator.runScheduledPoll();

        assertThat(openAlerts()).hasSize(1);
        HrmAlertEvent alert = openAlerts().get(0);
        assertThat(alert.getAlertType()).isEqualTo("ENCODING_CONVERTED");
        assertThat(alert.getSeverity()).isEqualTo("INFO");
        assertThat(alert.getMessage()).contains("windows-1252");

        transaction.executeWithoutResult(ignored -> alertDao.acknowledge(alert.getId(), "999998", clock.instant()));
        server.put("report_3.enc", NOT_UTF8);
        orchestrator.runScheduledPoll();
        assertThat(openAlerts()).hasSize(1);
    }

    /** The clock of the orchestrator in this class is wrong, as that of a server may be; the database's is right. */
    @ParameterizedTest(name = "a lease that ends {0} from now: {1}")
    @CsvSource({"PT-1M, SUCCESS", "PT10M, SKIPPED_LOCKED", "PT17M, SKIPPED_LOCKED", "PT72H, SUCCESS"})
    void shouldPollAgain_onceALeftOverLeaseCannotBeAlive(Duration end, String expected) {
        leaseOfAnotherServer(end);
        server.put("report_1.enc", "FAKE report 1");
        saveKey(RIGHT_KEY);

        assertThat(orchestrator.runScheduledPoll().getStatus()).isEqualTo(expected);
        assertThat(server.isEmpty()).isEqualTo("SUCCESS".equals(expected));
    }

    @Test
    void shouldRaiseTheOutageAlert_whenPollsAreSkippedInARow() {
        leaseOfAnotherServer(Duration.ofMinutes(10));
        for (int skipped = 1; skipped <= 2; skipped++) {
            orchestrator.runScheduledPoll();
            assertThat(status().consecutiveFailureCount()).isEqualTo(skipped);
            assertThat(openAlerts()).isEmpty();
        }
        pollByHand();
        assertThat(openAlerts()).as("asking during a poll is no failure of polling").isEmpty();

        orchestrator.runScheduledPoll();

        assertThat(openAlerts()).extracting(HrmAlertEvent::getAlertType).containsExactly("SFTP_OUTAGE");
        assertThat(status().lastFailureCategory()).isEqualTo("LEASE_HELD");

        leaseOfAnotherServer(Duration.ofMinutes(-1));
        orchestrator.runScheduledPoll();
        assertThat(status().consecutiveFailureCount()).isZero();
    }

    @Test
    void shouldCloseTheRunAsFailed_whenMemoryRunsOut() {
        saveKey(RIGHT_KEY);
        server.put("report_1.enc", "FAKE report 1");
        duringNextFile = () -> {
            throw new OutOfMemoryError("FAKE");
        };

        assertThatThrownBy(orchestrator::runScheduledPoll).isInstanceOf(OutOfMemoryError.class);

        assertThat(runDao.findRecent(0)).singleElement().satisfies(run -> {
            assertThat(run.getStatus()).isEqualTo(RunStatus.FAILED.name());
            assertThat(run.getCompletedAt()).isNotNull();
        });
        assertThat(status().consecutiveFailureCount()).isEqualTo(1);
        assertThat(orchestrator.runScheduledPoll().getFilesIngested()).isEqualTo(1);
    }

    @Test
    void shouldCountRunsThatNeverFinished_towardsTheOutageAlert() {
        // Pre-success unfinished run (ID < last success) is closed without counting; post-success
        // unfinished runs count by monotonic ID even when one has a stepped-back startedAt clock.
        unfinishedRun(clock.instant().minus(Duration.ofMinutes(30)));
        succeededRun(clock.instant());
        assertThat(status().lastSuccessAt()).isNotNull();
        for (int minutes : new int[] {-15, 60}) {
            unfinishedRun(clock.instant().plus(Duration.ofMinutes(minutes)));
        }
        server.put("report_1.enc", "FAKE report 1");

        orchestrator.runScheduledPoll();

        assertThat(runDao.findRecent(0)).hasSize(5).allSatisfy(run -> {
            assertThat(run.getStatus()).isNotEqualTo(RunStatus.RUNNING.name());
            assertThat(run.getCompletedAt()).isNotNull();
        });
        assertThat(status().consecutiveFailureCount())
                .as("two unfinished runs since the last success, and this one").isEqualTo(3);
        assertThat(openAlerts()).extracting(HrmAlertEvent::getAlertType).contains("SFTP_OUTAGE");
    }

    @Test
    void shouldCountThePollsSkippedMeanwhile_whenARunNeverFinishedAfterAnAcknowledgedOutage() {
        saveKey(RIGHT_KEY);
        failingPolls(HrmSftpException.Category.CONNECTION_FAILED, 3);
        openAlerts().forEach(this::acknowledge);
        unreachable = null;
        orchestrator.runScheduledPoll();

        time = time.plus(Duration.ofMinutes(30));
        unfinishedRun(time);
        leaseOfAnotherServer(Duration.ofMinutes(10));
        orchestrator.runScheduledPoll();
        orchestrator.runScheduledPoll();
        assertThat(openAlerts()).isEmpty();
        leaseOfAnotherServer(Duration.ofMinutes(-1));
        orchestrator.runScheduledPoll();

        assertThat(openAlerts()).singleElement()
                .satisfies(alert -> assertThat(alert.getMessage()).contains("INTERRUPTED"));
    }

    @Test
    void shouldFetchANewReport_behindFilesTheServerWillNotDelete() {
        saveKey(RIGHT_KEY);
        refusesToDelete = true;
        for (int number = 0; number < FILES_PER_POLL; number++) {
            server.put("a_%03d.enc".formatted(number), "FAKE report " + number);
        }
        assertThat(orchestrator.runScheduledPoll().getFilesIngested()).isEqualTo(FILES_PER_POLL);
        server.put("b_new.enc", "FAKE new report");

        for (int poll = 1; poll <= 3; poll++) {
            HrmPollRun run = orchestrator.runScheduledPoll();
            assertThat(run.getFilesIngested()).as("poll %d", poll).isEqualTo(poll == 1 ? 1 : 0);
            assertThat(run.getStatus()).as("the refusal stays visible").isEqualTo(RunStatus.PARTIAL.name());
        }

        assertThat(fetched).as("every report is fetched once").hasSize(FILES_PER_POLL + 1).doesNotHaveDuplicates();
        assertThat(refusedDeletes).as("few of them are tried again at each poll").isLessThan(3 * FILES_PER_POLL);
        assertThat(openAlerts()).extracting(HrmAlertEvent::getAlertType).containsExactly("ACK_FAILURE");

        refusesToDelete = false;
        for (int poll = 1; poll <= 3; poll++) {
            orchestrator.runScheduledPoll();
        }
        assertThat(server).as("deleted once the server allows it").isEmpty();
        assertThat(fetched).hasSize(FILES_PER_POLL + 1);
        assertThat(runDao.findRecent(1)).extracting(HrmPollRun::getStatus).containsExactly(RunStatus.SUCCESS.name());
    }

    @ParameterizedTest(name = "replaced during the next poll: {0}")
    @ValueSource(booleans = {false, true})
    void shouldFetchAnotherReport_sentUnderTheNameOfAnUndeletedOne(boolean duringThePoll) {
        saveKey(RIGHT_KEY);
        refusesToDelete = true;
        list("report_1.enc", "FAKE report 1", 800, 1_700_000_000L);
        orchestrator.runScheduledPoll();
        refusesToDelete = false;
        Runnable replacement = () -> list("report_1.enc", "FAKE report 2", 800, 1_700_003_600L);
        if (duringThePoll) {
            server.put("report_0.enc", "FAKE report 0");
            duringNextFile = replacement;
            orchestrator.runScheduledPoll();
        } else {
            replacement.run();
        }

        orchestrator.runScheduledPoll();

        assertThat(fetched).as("not deleted unread").contains("FAKE report 2");
        assertThat(server).isEmpty();
    }

    @Test
    void shouldLeaveAStoredReportAlone_onceDeletingIsSwitchedOff() {
        saveKey(RIGHT_KEY);
        refusesToDelete = true;
        server.put("report_1.enc", "FAKE report 1");
        orchestrator.runScheduledPoll();
        deleteRemote = false;
        saveKey(null);

        assertThat(orchestrator.runScheduledPoll().getStatus()).isEqualTo(RunStatus.SUCCESS.name());

        assertThat(fetched).hasSize(1);
        assertThat(refusedDeletes).isEqualTo(1);
    }

    @Test
    void shouldFetchAFailedReportAgain_whenAnotherOneBreaksOffEveryPoll() {
        saveKey(RIGHT_KEY);
        server.put("a_breaks.enc", TOO_MUCH_MEMORY);
        server.put("b_not_stored.enc", NOT_STORED);
        server.put("c_unreadable.enc", UNREADABLE);
        for (int poll = 1; poll <= 3; poll++) {
            assertThatThrownBy(orchestrator::runScheduledPoll).isInstanceOf(OutOfMemoryError.class);
        }
        server.put("b_not_stored.enc", "FAKE report 1");
        server.put("c_unreadable.enc", "FAKE report 2");

        assertThatThrownBy(this::retrySkippedFiles).isInstanceOf(OutOfMemoryError.class);

        assertThat(server).containsOnlyKeys("a_breaks.enc");
    }

    @Test
    void shouldFetchAFailedReportAgain_whenMoreFailThanOnePollTakes() {
        saveKey(RIGHT_KEY);
        for (int number = 0; number < FILES_PER_POLL; number++) {
            server.put("a_%03d.enc".formatted(number), NOT_STORED);
        }
        orchestrator.runScheduledPoll();
        server.put("b_1.enc", NOT_STORED);
        orchestrator.runScheduledPoll();
        server.put("b_1.enc", "FAKE report 1");

        assertThat(orchestrator.runScheduledPoll().getFilesDiscovered()).isEqualTo(FILES_PER_POLL);

        assertThat(server).doesNotContainKey("b_1.enc");
    }

    @ParameterizedTest
    @ValueSource(strings = {NOT_STORED, TOO_MUCH_MEMORY})
    void shouldTakeReportsNotSeenBeforeFirst_whenOthersKeepFailing(String failing) {
        saveKey(RIGHT_KEY);
        for (int number = 0; number < FILES_PER_POLL; number++) {
            server.put("a_%03d.enc".formatted(number), failing);
        }
        server.put("b_new.enc", "FAKE new report");

        for (int poll = 1; poll <= 2; poll++) {
            try {
                assertThat(orchestrator.runScheduledPoll().getFilesDiscovered()).isEqualTo(FILES_PER_POLL);
            } catch (OutOfMemoryError expected) {
                assertThat(failing).isEqualTo(TOO_MUCH_MEMORY);
                server.keySet().retainAll(List.of("a_000.enc", "b_new.enc"));
            }
        }

        assertThat(server).doesNotContainKey("b_new.enc");
    }

    @ParameterizedTest
    @EnumSource(value = HrmSftpException.Category.class, names = {"CONNECTION_FAILED", "HOST_KEY_MISMATCH"})
    void shouldKeepOneAlertOfAKind_whilePollsKeepFailing(HrmSftpException.Category reason) {
        saveKey(RIGHT_KEY);
        List<HrmPollRun> runs = failingPolls(reason, 7);

        List<HrmAlertEvent> outage = openAlerts("SFTP_OUTAGE");
        assertThat(outage).singleElement().satisfies(alert -> {
            assertThat(alert.getMessage()).as("the present state").contains("7").contains(reason.name());
            assertThat(alert.getPollRunId()).isEqualTo(runs.get(6).getId());
            assertThat(alert.getCreatedAt()).as("since when").isEqualTo(runs.get(2).getStartedAt());
        });
        assertThat(openAlerts("HOST_KEY_MISMATCH"))
                .hasSize(reason == HrmSftpException.Category.HOST_KEY_MISMATCH ? 1 : 0);
    }

    @Test
    void shouldKeepOneOutageAlert_whenEveryReportFails() {
        saveKey(RIGHT_KEY);
        server.put("report_1.enc", NOT_STORED);
        for (int poll = 0; poll < 5; poll++) {
            orchestrator.runScheduledPoll();
        }

        assertThat(openAlerts("SFTP_OUTAGE")).singleElement()
                .satisfies(alert -> assertThat(alert.getMessage()).contains("5"));
    }

    @Test
    void shouldStaySilentForThatOutage_onceItsAlertIsAcknowledged() {
        saveKey(RIGHT_KEY);
        failingPolls(HrmSftpException.Category.HOST_KEY_MISMATCH, 4);
        openAlerts().forEach(this::acknowledge);

        failingPolls(HrmSftpException.Category.HOST_KEY_MISMATCH, 4);
        assertThat(openAlerts()).isEmpty();

        unreachable = null;
        orchestrator.runScheduledPoll();
        failingPolls(HrmSftpException.Category.HOST_KEY_MISMATCH, 4);

        assertThat(openAlerts()).as("another outage").extracting(HrmAlertEvent::getAlertType)
                .containsExactlyInAnyOrder("SFTP_OUTAGE", "HOST_KEY_MISMATCH");
    }

    @Test
    void shouldDateTheAlertAnew_whenAnotherOutageFollowsAnUnacknowledgedOne() {
        saveKey(RIGHT_KEY);
        failingPolls(HrmSftpException.Category.CONNECTION_FAILED, 4);
        unreachable = null;
        orchestrator.runScheduledPoll();

        List<HrmPollRun> runs = failingPolls(HrmSftpException.Category.CONNECTION_FAILED, 4);

        assertThat(openAlerts("SFTP_OUTAGE")).singleElement().satisfies(alert ->
                assertThat(alert.getCreatedAt()).isEqualTo(runs.get(2).getStartedAt()));
        openAlerts().forEach(this::acknowledge);
        failingPolls(HrmSftpException.Category.CONNECTION_FAILED, 1);
        assertThat(openAlerts()).isEmpty();
    }

    /** One file that can never be stored keeps the failures from ending, although all other reports arrive. */
    @ParameterizedTest
    @EnumSource(value = HrmSftpException.Category.class, names = {"CONNECTION_FAILED", "HOST_KEY_MISMATCH"})
    void shouldTellOfALaterOutage_afterTheAlertAboutOneFileWasAcknowledged(HrmSftpException.Category reason) {
        pollUntilTheAlertAboutOneFileIsAcknowledged();

        for (int outage = 1; outage <= 2; outage++) {
            pollsWithANewReport("FAKE report", 3);
            assertThat(openAlerts()).as("that file is known").isEmpty();

            failingPolls(reason, 2);
            assertThat(openAlerts("SFTP_OUTAGE")).as("fewer than the clinic's threshold").isEmpty();
            List<HrmPollRun> runs = failingPolls(reason, 2);

            assertThat(openAlerts("SFTP_OUTAGE")).as("outage %d", outage).singleElement().satisfies(alert -> {
                assertThat(alert.getMessage()).contains(reason.name());
                assertThat(alert.getCreatedAt()).isEqualTo(runs.get(0).getStartedAt());
            });
            assertThat(openAlerts("HOST_KEY_MISMATCH"))
                    .hasSize(reason == HrmSftpException.Category.HOST_KEY_MISMATCH ? 1 : 0);
            openAlerts().forEach(this::acknowledge);
            failingPolls(reason, 4);
            assertThat(openAlerts()).as("acknowledged").isEmpty();
            unreachable = null;
        }
    }

    @ParameterizedTest(name = "the known file: {0}, later reports: {1}")
    @CsvSource({
            NOT_STORED + "," + NOT_STORED,
            TOO_MUCH_MEMORY + "," + NOT_STORED,
            NOT_STORED + "," + TOO_MUCH_MEMORY,
            TOO_MUCH_MEMORY + "," + TOO_MUCH_MEMORY})
    void shouldTellThatNothingIsStoredAnyMore_afterTheAlertAboutOneFileWasAcknowledged(String known, String later) {
        pollUntilTheAlertAboutOneFileIsAcknowledged(known);

        for (int outage = 1; outage <= 2; outage++) {
            pollsWithANewReport(later, 2);
            assertThat(openAlerts()).as("fewer than the clinic's threshold").isEmpty();
            pollsWithANewReport(later, 1);
            assertThat(openAlerts("SFTP_OUTAGE")).as("outage %d", outage).hasSize(1);

            pollThatMayBreakOff();
            openAlerts().forEach(this::acknowledge);
            pollsWithANewReport(later, 4);
            assertThat(openAlerts()).as("more reports of the same outage").isEmpty();

            server.replaceAll((name, content) -> "a_bad.enc".equals(name) ? known : "FAKE report");
            pollsWithANewReport("FAKE report", 3);
            assertThat(openAlerts()).as("only that file is left, which is known").isEmpty();
        }
    }

    @Test
    void shouldTellAtOnceOfAFailedFetchByHand_afterTheAlertAboutOneFileWasAcknowledged() {
        pollUntilTheAlertAboutOneFileIsAcknowledged();
        assertThat(pollByHand().getStatus()).isEqualTo(RunStatus.FAILED.name());
        assertThat(openAlerts()).as("that file is known").isEmpty();

        unreachable = HrmSftpException.Category.CONNECTION_FAILED;
        pollByHand();

        assertThat(openAlerts("SFTP_OUTAGE")).hasSize(1);
    }

    @Test
    void shouldTellTheNewReasonOnce_whenAnAcknowledgedOutageGoesOnForAnother() {
        saveKey(RIGHT_KEY);
        failingPolls(HrmSftpException.Category.CONNECTION_FAILED, 4);
        openAlerts().forEach(this::acknowledge);

        failingPolls(HrmSftpException.Category.AUTH_FAILED, 2);

        assertThat(openAlerts()).singleElement()
                .satisfies(alert -> assertThat(alert.getMessage()).contains("AUTH_FAILED"));
        openAlerts().forEach(this::acknowledge);
        failingPolls(HrmSftpException.Category.CONNECTION_FAILED, 2);
        failingPolls(HrmSftpException.Category.AUTH_FAILED, 2);
        assertThat(openAlerts()).as("both reasons are known").isEmpty();
    }

    @Test
    void shouldTellOfALaterOutage_whenTheAcknowledgedAlertIsDatedInTheFuture() {
        saveKey(RIGHT_KEY);
        Instant right = time;
        time = right.plus(Duration.ofDays(30));
        failingPolls(HrmSftpException.Category.CONNECTION_FAILED, 3);
        openAlerts().forEach(this::acknowledge);
        time = right;
        unreachable = null;
        orchestrator.runScheduledPoll();

        failingPolls(HrmSftpException.Category.CONNECTION_FAILED, 3);

        assertThat(openAlerts("SFTP_OUTAGE")).hasSize(1);
    }

    @Test
    void shouldStaySilentForThatOutage_whenTheLastSuccessIsDatedInTheFuture() {
        saveKey(RIGHT_KEY);
        Instant right = time;
        time = right.plus(Duration.ofDays(30));
        orchestrator.runScheduledPoll();
        time = right;
        failingPolls(HrmSftpException.Category.CONNECTION_FAILED, 3);
        openAlerts().forEach(this::acknowledge);

        failingPolls(HrmSftpException.Category.CONNECTION_FAILED, 3);

        assertThat(openAlerts()).isEmpty();
    }

    /** Alerts that were raised before one alert followed the trouble; none of them names a file. */
    @ParameterizedTest
    @ValueSource(strings = {"SFTP_OUTAGE", "HOST_KEY_MISMATCH", "ACK_FAILURE"})
    void shouldCloseTheRepeatedAlertsOfAKind_withOneAcknowledgement(String type) {
        HrmAlertEvent file = alert("FILE_REFUSED");
        alert(type);
        alert(type);
        HrmAlertEvent last = alert(type);

        acknowledge(last);

        assertThat(openAlerts()).extracting(HrmAlertEvent::getId).containsExactly(file.getId());
    }

    @Test
    void shouldReachEveryAlert_throughThePagesOfTheConfiguration() throws Exception {
        for (int number = 0; number < 120; number++) {
            alert("DECRYPT_FAILURE");
        }

        List<Long> seen = new ArrayList<>();
        for (int page = 1; page <= 3; page++) {
            configuration(String.valueOf(page)).openAlerts().forEach(alert -> seen.add(alert.id()));
        }

        assertThat(seen).hasSize(120).doesNotHaveDuplicates();
        for (String beyond : List.of("4", "99999999999", "0", "-1", "FAKE", "")) {
            assertThat(configuration(beyond).openAlerts()).as("page " + beyond).isNotEmpty();
        }
    }

    @Test
    void shouldFetchReports_forAProviderWithoutAdministrativeRights() {
        saveKey(RIGHT_KEY);
        server.put("report_1.enc", "FAKE report 1");

        HrmPollRun run = fetchReports(provider);

        assertThat(run.getFilesIngested()).isEqualTo(1);
        assertThat(run.getTriggerType()).isEqualTo("MANUAL");
        assertThat(run.getTriggeredByProvider()).isEqualTo("999997");
        LoggedInInfo clerk = mock(LoggedInInfo.class);
        assertThatThrownBy(() -> fetchReports(clerk)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_hrm)");
    }

    @Test
    void shouldReturnTheLastFetch_whenAskedAgainWithinMinutes() {
        saveKey(RIGHT_KEY);
        orchestrator.runScheduledPoll();
        HrmPollRun first = fetchReports(provider);
        assertThat(first.getStatus()).as("a scheduled poll does not count").isEqualTo(RunStatus.SUCCESS.name());
        server.put("report_1.enc", "FAKE report 1");

        time = time.plus(Duration.ofMinutes(4));
        assertThat(fetchReports(admin).getId()).as("one gap for everybody").isEqualTo(first.getId());
        assertThat(server).hasSize(1);
        assertThat(orchestrator.nextFetchAt()).hasValue(first.getStartedAt().plus(Duration.ofMinutes(5)));
        assertThat(pollByHand().getFilesIngested()).as("an administrator who tests the settings").isEqualTo(1);

        time = time.plus(Duration.ofMinutes(5));
        assertThat(orchestrator.nextFetchAt()).isEmpty();
        assertThat(fetchReports(provider).getId()).isNotEqualTo(first.getId());
    }

    @Test
    void shouldFetchAtOnce_whenTheLastAttemptDidNotRun() {
        saveKey(RIGHT_KEY);
        leaseOfAnotherServer(Duration.ofMinutes(10));
        assertThat(fetchReports(provider).getStatus()).isEqualTo(RunStatus.SKIPPED_LOCKED.name());
        assertThat(orchestrator.nextFetchAt()).isEmpty();
        leaseOfAnotherServer(Duration.ofMinutes(-1));

        assertThat(fetchReports(provider).getStatus()).isEqualTo(RunStatus.SUCCESS.name());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldAlertTheAdministratorAtOnce_whenAFetchByHandFails(boolean serverReached) {
        saveKey(RIGHT_KEY);
        if (serverReached) {
            server.put("report_1.enc", NOT_STORED);
        } else {
            unreachable = HrmSftpException.Category.CONNECTION_FAILED;
        }

        assertThat(fetchReports(provider).getStatus()).isEqualTo(RunStatus.FAILED.name());

        assertThat(openAlerts()).extracting(HrmAlertEvent::getAlertType).containsExactly("SFTP_OUTAGE");
    }

    private HrmPollRun fetchReports(LoggedInInfo user) {
        try (MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
            return orchestrator.fetchReports(user);
        }
    }

    private HrmAdminConfigViewModel configuration(String alertsPage) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/ViewHrmConfig");
        request.setParameter("alertsPage", alertsPage);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), admin);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(admin), eq("_admin.hrm"), anyString(), isNull())).thenReturn(true);
        try (MockedStatic<CurrentRequest> servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
            newController(ViewHrmConfigController.class, security, new HrmFeatureAvailability(() -> "ON"), runDao, alertDao).execute();
        }
        return (HrmAdminConfigViewModel) request.getAttribute(ViewHrmConfigController.VIEW_MODEL_ATTR);
    }

    /** Polls every half hour while the server cannot be reached. */
    private List<HrmPollRun> failingPolls(HrmSftpException.Category reason, int polls) {
        unreachable = reason;
        List<HrmPollRun> runs = new ArrayList<>();
        for (int poll = 0; poll < polls; poll++) {
            time = time.plus(Duration.ofMinutes(30));
            runs.add(orchestrator.runScheduledPoll());
        }
        time = time.plus(Duration.ofMinutes(30));
        return runs;
    }

    /** One file fails at every poll, so that no poll is a success any more. */
    private void pollUntilTheAlertAboutOneFileIsAcknowledged() {
        pollUntilTheAlertAboutOneFileIsAcknowledged(NOT_STORED);
    }

    private void pollUntilTheAlertAboutOneFileIsAcknowledged(String content) {
        saveKey(RIGHT_KEY);
        server.put("a_bad.enc", content);
        pollsWithANewReport("FAKE report", 4);
        assertThat(openAlerts()).extracting(HrmAlertEvent::getAlertType).containsExactly("SFTP_OUTAGE");
        openAlerts().forEach(this::acknowledge);
    }

    private void pollsWithANewReport(String content, int polls) {
        for (int poll = 0; poll < polls; poll++) {
            time = time.plus(Duration.ofMinutes(30));
            server.put("b_" + time.getEpochSecond() + ".enc", content);
            pollThatMayBreakOff();
        }
    }

    private void pollThatMayBreakOff() {
        try {
            orchestrator.runScheduledPoll();
        } catch (OutOfMemoryError broken) {
            assertThat(server).containsValue(TOO_MUCH_MEMORY);
        }
    }

    private HrmAlertEvent alert(String type) {
        return transaction.execute(ignored -> {
            HrmAlertEvent alert = new HrmAlertEvent();
            alert.setAlertType(type);
            alert.setSeverity("WARNING");
            alert.setMessage("FAKE alert");
            alert.setCreatedAt(time);
            alert.setLastUpdateDate(time);
            entities.persist(alert);
            return alert;
        });
    }

    private void acknowledge(HrmAlertEvent alert) {
        try (MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
            assertThat(orchestrator.acknowledgeAlert(admin, alert.getId())).isTrue();
        }
    }

    private List<HrmAlertEvent> openAlerts(String type) {
        return openAlerts().stream().filter(alert -> type.equals(alert.getAlertType())).toList();
    }

    /** What a server leaves behind that stops in the middle of a poll. */
    private void unfinishedRun(Instant started) {
        transaction.executeWithoutResult(ignored -> {
            HrmPollRun run = new HrmPollRun();
            run.setTriggerType("SCHEDULED");
            run.setStartedAt(started);
            run.setStatus(RunStatus.RUNNING.name());
            run.setLastUpdateDate(started);
            entities.persist(run);
        });
    }

    /** A completed successful run stored directly without running closeUnfinishedRuns first. */
    private void succeededRun(Instant completed) {
        transaction.executeWithoutResult(ignored -> {
            HrmPollRun run = new HrmPollRun();
            run.setTriggerType("SCHEDULED");
            run.setStartedAt(completed);
            run.setCompletedAt(completed);
            run.setStatus(RunStatus.SUCCESS.name());
            run.setLastUpdateDate(completed);
            entities.persist(run);
            HrmSftpConfig cfg = configDao.findSingletonForUpdate().orElseThrow();
            cfg.setLastSuccessAt(completed);
            cfg.setConsecutiveFailureCount(0);
            cfg.setLastUpdateDate(completed);
            configDao.saveOrUpdate(cfg);
        });
    }

    private void leaseOfAnotherServer(Duration end) {
        transaction.executeWithoutResult(ignored -> {
            HrmPollLock lease = new HrmPollLock();
            lease.setOwnerNode("another-server:FAKE");
            lease.setAcquiredAt(Instant.now().plus(end).minus(Duration.ofMinutes(15)));
            lease.setExpiresAt(Instant.now().plus(end));
            lease.setLastUpdateDate(lease.getAcquiredAt());
            entities.merge(lease);
        });
    }

    private HrmPollRun pollByHand() {
        try (MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
            return orchestrator.triggerManualPoll(admin);
        }
    }

    private List<HrmAlertEvent> openAlerts() {
        return alertDao.findUnacknowledged(0);
    }

    private void list(String name, String content, long size, long modified) {
        server.put(name, content);
        listed.put(name, new HrmRemoteFile(name, size, modified));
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
        request.setMaxFileSizeBytes(maximumSize);
        request.setDeleteRemoteAfterCommit(deleteRemote);
        transaction.executeWithoutResult(ignored -> vault.saveConfigInternal(request, "999998"));
    }

    /** Lists files as the real client does: a skipped file is passed over before the limit applies. */
    private HrmSftpClient connection() {
        HrmSftpClient client = mock(HrmSftpClient.class);
        try {
            if (unreachable != null) {
                doThrow(new HrmSftpException(unreachable, "FAKE unreachable")).when(client).connect(any());
            }
            when(client.listFiles(anyString(), anyInt()))
                    .thenAnswer(call -> listing(call.getArgument(1), file -> false));
            when(client.listFiles(anyString(), anyInt(), any()))
                    .thenAnswer(call -> listing(call.getArgument(1), call.getArgument(2)));
            doAnswer(call -> {
                if (!deleted(call.getArgument(1))) {
                    throw new HrmSftpException(HrmSftpException.Category.DELETE_FAILED, "FAKE permission denied");
                }
                return null;
            }).when(client).deleteFile(anyString(), anyString());
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
        return client;
    }

    private boolean deleted(String name) {
        if (refusesToDelete) {
            refusedDeletes++;
            return false;
        }
        server.remove(name);
        return true;
    }

    private List<HrmRemoteFile> listing(int limit, Predicate<HrmRemoteFile> skipped) {
        return server.keySet().stream()
                .map(name -> listed.getOrDefault(name, new HrmRemoteFile(name, 64, 1_700_000_000L)))
                .filter(skipped.negate()).limit(limit).toList();
    }

    /**
     * Stands for download, decryption and storage: only the right key opens a file, and a stored file leaves the
     * server unless that is switched off.
     */
    private HrmIngestionPipelineService readsOnlyWithTheRightKey() {
        HrmIngestionPipelineService pipeline = mock(HrmIngestionPipelineService.class);
        when(pipeline.ingestRemoteFile(any(), anyString(), any(), anyString(), anyInt(), anyBoolean(), any()))
                .thenAnswer(call -> {
                    Runnable meanwhile = duringNextFile;
                    duringNextFile = () -> { };
                    meanwhile.run();
                    HrmRemoteFile file = call.getArgument(2);
                    String nameHash = HrmRemoteFilenameValidator.sha256Hex(file.filename());
                    String content = server.get(file.filename());
                    fetched.add(content);
                    if (file.filename().contains("*")) {
                        return new HrmIngestionResult(
                                Outcome.STORAGE_FAILED, null, null, nameHash, null, false, "INVALID_FILENAME");
                    }
                    if (file.sizeBytes() > call.<Integer>getArgument(4)) {
                        return new HrmIngestionResult(
                                Outcome.STORAGE_FAILED, null, null, nameHash, null, false, "FILE_TOO_LARGE");
                    }
                    if (!RIGHT_KEY.equals(call.getArgument(3))) {
                        return new HrmIngestionResult(
                                Outcome.DECRYPT_FAILED, null, null, nameHash, null, false, "BAD_PADDING_OR_KEY");
                    }
                    if (UNREADABLE.equals(server.get(file.filename()))) {
                        return new HrmIngestionResult(
                                Outcome.SCHEMA_INVALID, null, null, nameHash, null, false, "SCHEMA_INVALID");
                    }
                    if (NOT_STORED.equals(content)) {
                        return new HrmIngestionResult(
                                Outcome.PERSIST_FAILED, null, null, nameHash, null, false, "PERSISTENCE_FAILED");
                    }
                    if (TOO_MUCH_MEMORY.equals(content)) {
                        throw new OutOfMemoryError("FAKE");
                    }
                    String formerEncoding = NOT_UTF8.equals(content) ? "windows-1252" : null;
                    boolean delete = call.getArgument(5);
                    boolean deleted = delete && deleted(file.filename());
                    return new HrmIngestionResult(
                            delete && !deleted ? Outcome.COMMITTED_ACK_FAILED : Outcome.INGESTED, Outcome.INGESTED, 1,
                            nameHash, "a".repeat(64), deleted, delete && !deleted ? "REMOTE_RM_FAILED" : null,
                            formerEncoding);
                });
        return pipeline;
    }

    private static <T extends AbstractDaoImpl<?>> T bind(T dao, EntityManagerFactory factory) {
        ReflectionTestUtils.setField(dao, "entityManager", SharedEntityManagerCreator.createSharedEntityManager(factory));
        return dao;
    }
}
