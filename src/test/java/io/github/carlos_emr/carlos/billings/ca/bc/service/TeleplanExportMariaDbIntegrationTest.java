/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.WcbDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanC12;
import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.TeleplanFileController;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbCorrectionController;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbCorrectionLoader;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbCorrectionService;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbReportController;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbReportForm;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbReportLoader;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbReportService;
import io.github.carlos_emr.carlos.billings.ca.service.LegacyBillingCorrectionVersion;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.ui.ExtendedModelMap;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** File writer, scoped publication, rollback and database generation lock contracts. @since 2026-11-09 */
@Tag("integration") @Tag("dao") @Tag("mariadb-native")
@EnabledIfEnvironmentVariable(named="CARLOS_TEST_MARIADB_DAO", matches="true")
@EnabledIfEnvironmentVariable(named="CARLOS_TEST_MARIADB_SCHEMA", matches="flyway")
@EnabledIfEnvironmentVariable(named="CARLOS_TEST_MARIADB_PROVINCE", matches="bc")
@ContextConfiguration(inheritLocations=false, locations="classpath:test-bc-live-export-context.xml")
@Transactional(propagation=Propagation.NOT_SUPPORTED)
class TeleplanExportMariaDbIntegrationTest extends CarlosTestBase {
    @Autowired TeleplanExportCoordinator coordinator;
    @Autowired TeleplanBatchPublisher publisher;
    @Autowired DataSource dataSource;
    @Autowired CacheManager cacheManager;
    @TempDir Path directory;
    JdbcTemplate jdbc;
    String previousHome;
    String previousCenter;
    int wcbId;
    private int batchNumber;
    private int previousLog;
    private java.util.List<java.util.Map<String,Object>> sequences;
    private static final String FIRST = "HK261101_120000_001";
    private static final String SECOND = "HK261101_120000_002";
    private static final int BILL=9556001;
    private static final int MASTER=9556002;
    /** The scope of an unrestricted billing administrator; scoped refusals are tested separately. */
    private static final BcTeleplanAccessValidator.Scope CLINIC_WIDE =
            new BcTeleplanAccessValidator.Scope(true, java.util.Set.of(), java.util.Set.of());

    @BeforeEach
    void seedCommittedSource() {
        jdbc=new JdbcTemplate(dataSource);
        previousLog = jdbc.queryForObject("SELECT COALESCE(MAX(log_no),0) FROM log_teleplantx", Integer.class);
        sequences = jdbc.queryForList("SELECT id, value FROM property WHERE name='teleplan_sequence'");
        clearSeededTableCaches();
        new io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanSequenceDAO(
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.PropertyDao.class))
                .saveUpdateSequence(400);
        clearSeededTableCaches();
        CarlosProperties properties=CarlosProperties.getInstance();
        previousHome=properties.getProperty("HOME_DIR"); previousCenter=properties.getProperty("dataCenterId");
        properties.setProperty("HOME_DIR",directory.toString()); properties.setProperty("dataCenterId","00001");
        jdbc.update("INSERT INTO provider (provider_no,first_name,last_name,ohip_no,billing_no,provider_type,status,comments,lastUpdateDate) "
                + "VALUES ('BC60','FAKE','Export','91234','81234','doctor','1','',NOW())");
        jdbc.update("INSERT INTO billing (billing_no,provider_no,provider_ohip_no,demographic_no,demographic_name,billingtype,status,billing_date,visitdate) "
                + "VALUES (?,'BC60','91234',985560,'FAKE,Export','MSP','O','2026-11-01','2026-11-01')",BILL);
        jdbc.update("INSERT INTO billingmaster (billingmaster_no,billing_no,billingstatus,service_date,bill_amount,billing_unit,payee_no,practitioner_no,datacenter,billing_code,correspondence_code,demographic_no,appointment_no,paymentMethod,claimcode) "
                + "VALUES (?,?,'O','20261101','12.34','1','81234','91234','00001','00100','0',985560,0,1,'C02')",MASTER,BILL);
        jdbc.update("UPDATE billing SET appointment_no=0,clinic_no=0 WHERE billing_no=?",BILL);
        jdbc.update("UPDATE billingmaster SET demographic_no=985560,appointment_no=0,paymentMethod=1,dx_code1='250',claimcode='C02' WHERE billingmaster_no=?",MASTER);
    }

    @AfterEach
    void removeCommittedSource() {
        if (jdbc != null) {
            jdbc.update("DELETE FROM teleplan_submission_link WHERE billingmaster_no IN (?,?)", MASTER, MASTER+10);
            jdbc.update("DELETE FROM log_teleplantx WHERE log_no>? AND (billingmaster_no IN (?,?) OR claim LIKE 'VS1%')", previousLog, MASTER, MASTER+10);
            if (sequences.isEmpty()) jdbc.update("DELETE FROM property WHERE name='teleplan_sequence'");
            else for (var row : sequences) jdbc.update("UPDATE property SET value=? WHERE id=?", row.get("value"), row.get("id"));
            jdbc.update("DELETE FROM billactivity WHERE creator='BC60'");
            jdbc.update("DELETE FROM wcb WHERE demographic_no=985560");
            jdbc.update("DELETE FROM billingservice WHERE description='FAKE-Wcb-6097'");
            jdbc.update("DELETE FROM billing_history WHERE billingmaster_no=?", MASTER);
            jdbc.update("DELETE FROM billingmaster WHERE billingmaster_no IN (?,?)",MASTER,MASTER+10);
            jdbc.update("DELETE FROM billing WHERE billing_no IN (?,?)",BILL,BILL+10);
            jdbc.update("DELETE FROM provider WHERE provider_no IN ('BC60','BC61','BC62')");
            clearSeededTableCaches();
        }
        var properties=CarlosProperties.getInstance();
        if(previousHome==null) properties.remove("HOME_DIR"); else properties.setProperty("HOME_DIR",previousHome);
        if(previousCenter==null) properties.remove("dataCenterId"); else properties.setProperty("dataCenterId",previousCenter);
    }

    private void clearSeededTableCaches() {
        io.github.carlos_emr.carlos.config.DaoCacheSupport.evictAll(
                cacheManager,
                io.github.carlos_emr.carlos.config.CacheConfig.ACTIVE_PROVIDERS,
                io.github.carlos_emr.carlos.config.CacheConfig.PROVIDERS,
                io.github.carlos_emr.carlos.config.CacheConfig.PROPERTIES,
                io.github.carlos_emr.carlos.config.CacheConfig.BILLING_SERVICES,
                io.github.carlos_emr.carlos.config.CacheConfig.CTL_BILLING_CONFIG);
    }

    private int generate(BcTeleplanAccessValidator.Scope scope) throws Exception {
        return coordinator.generate(() -> {
            publisher.publish(directory.toString(), () -> {
                var submission = build(false);
                BcTeleplanAccessValidator.requireContributors(scope, submission.getCoveredPractitioners());
                if (submission.getNumClaims() == 0) throw new IllegalStateException("No eligible claims");
                return submission.prepareBatch(++batchNumber == 1 ? FIRST : SECOND, "K",
                        String.valueOf(batchNumber), "BC60",
                        new io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanSubmission.BatchDaos(
                                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao.class),
                                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO.class),
                                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.LogTeleplanTxDao.class),
                                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanSubmissionLinkDao.class),
                                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.PropertyDao.class)));
            });
            return 1;
        });
    }

    @Test
    void shouldDownloadBothFilesGeneratedByTheDefaultForm_forTheContributingPractitioner() throws Exception {
        jdbc.update("UPDATE billing SET appointment_no=0, clinic_no=0 WHERE billing_no=?", BILL);
        jdbc.update("UPDATE billingmaster SET demographic_no=985560, appointment_no=0, paymentMethod=0, "
                + "dx_code1='250' WHERE billingmaster_no=?", MASTER);
        var login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("BC60");
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(login, "_billing", "w", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_billing", "r", null)).thenReturn(true);
        var controller = newController(TeleplanFileController.class, security, mock(TeleplanBatchSendService.class));
        var generated = new MockHttpServletResponse();
        var page = new ExtendedModelMap();
        controller.generate("91234", null, login, generated, page);
        assertThat(generated.getStatus()).isEqualTo(200);
        assertThat(page.getAttribute("error")).isNull();
        var batch = jdbc.queryForMap("SELECT provideroHipNo, ohipFilename, htmlFilename, "
                + "teleplan_msp_practitioners, teleplan_html_practitioners FROM billactivity WHERE creator='BC60'");
        assertThat(batch).containsEntry("provideroHipNo", "91234");
        assertThat(batch).containsEntry("teleplan_msp_practitioners", "91234");
        assertThat(batch).containsEntry("teleplan_html_practitioners", "91234");

        for (String type : java.util.List.of("msp", "html")) {
            var response = new MockHttpServletResponse();

            controller.download((String) batch.get(type.equals("msp") ? "ohipFilename" : "htmlFilename"), type, login,
                    new MockHttpServletRequest(), response);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsByteArray()).isNotEmpty();
        }
    }

    @Test
    void shouldRecordEachPractitioner_whenTheClaimsAreInACorrectedInvoice() throws Exception {
        jdbc.update("INSERT INTO billingmaster (billingmaster_no,billing_no,billingstatus,service_date,bill_amount,"
                + "billing_unit,payee_no,practitioner_no,datacenter,billing_code,correspondence_code,demographic_no,appointment_no,paymentMethod,claimcode) "
                + "VALUES (?,?,'O','20261101','15.00','1','81234','91235','00001','00100','0',985560,0,1,'C02')", MASTER + 10, BILL);

        assertThat(generate(CLINIC_WIDE)).isEqualTo(1);

        var dao = SpringUtils.getBean(BillActivityDao.class);
        int id = jdbc.queryForObject("SELECT id FROM billactivity WHERE creator='BC60'", Integer.class);
        var batch = dao.find(id);
        assertThat(batch.getProviderOhipNo()).isEmpty();
        assertThat(batch.getTeleplanMspPractitioners()).containsExactly("91234", "91235");
        assertThat(batch.getTeleplanHtmlPractitioners()).containsExactly("91234", "91235");
        assertThat(Files.readString(directory.resolve(batch.getOhipFilename()))).contains("91234", "91235");

        var firstOnly = new BcTeleplanAccessValidator.Scope(false, java.util.Set.of(), java.util.Set.of("91234"));
        var both = new BcTeleplanAccessValidator.Scope(false, java.util.Set.of(), java.util.Set.of("91234", "91235"));
        assertThat(BcTeleplanAccessValidator.permitsBatch(batch, firstOnly)).isFalse();
        assertThat(BcTeleplanAccessValidator.permitsBatch(batch, both)).isTrue();
    }

    @Test
    void shouldLeaveTheInvoicePendingAndPublishNothing_whenACorrectedLineIsOutsideTheWriteScope() throws Exception {
        jdbc.update("INSERT INTO billingmaster (billingmaster_no,billing_no,billingstatus,service_date,bill_amount,"
                + "billing_unit,payee_no,practitioner_no,datacenter,billing_code,correspondence_code,demographic_no,appointment_no,paymentMethod,claimcode) "
                + "VALUES (?,?,'O','20261101','15.00','1','81234','91235','00001','00100','0',985560,0,1,'C02')", MASTER + 10, BILL);
        int logsBefore = jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx", Integer.class);
        var headerOnly = new BcTeleplanAccessValidator.Scope(false, java.util.Set.of("BC60"), java.util.Set.of("91234"));

        assertThatThrownBy(() -> generate(headerOnly))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.billing)");

        assertThat(jdbc.queryForObject("SELECT status FROM billing WHERE billing_no=?", String.class, BILL)).isEqualTo("O");
        assertThat(jdbc.queryForList("SELECT billingstatus FROM billingmaster WHERE billing_no=? ORDER BY billingmaster_no",
                String.class, BILL)).containsExactly("O", "O");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billactivity WHERE creator='BC60'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx", Integer.class)).isEqualTo(logsBefore);
        try (var published = Files.list(directory)) {
            // Only recovery bookkeeping may exist; no claim file or provider report was published.
            assertThat(published.map(path -> path.getFileName().toString()))
                    .noneMatch(name -> name.startsWith("HK"));
        }
    }

    @Test
    void shouldRefuseBeforeAnyWork_whenNoWriteScopeIsGiven() throws Exception {
        int logsBefore = jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx", Integer.class);

        assertThatThrownBy(() -> generate(null))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.billing)");

        assertThat(jdbc.queryForObject("SELECT status FROM billing WHERE billing_no=?", String.class, BILL)).isEqualTo("O");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billactivity WHERE creator='BC60'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx", Integer.class)).isEqualTo(logsBefore);
    }

    @Test
    void shouldCommitTheBatch_whenEveryContributingPractitionerIsInTheWriteScope() throws Exception {
        jdbc.update("INSERT INTO billingmaster (billingmaster_no,billing_no,billingstatus,service_date,bill_amount,"
                + "billing_unit,payee_no,practitioner_no,datacenter,billing_code,correspondence_code,demographic_no,appointment_no,paymentMethod,claimcode) "
                + "VALUES (?,?,'O','20261101','15.00','1','81234','91235','00001','00100','0',985560,0,1,'C02')", MASTER + 10, BILL);
        var both = new BcTeleplanAccessValidator.Scope(false, java.util.Set.of("BC60"), java.util.Set.of("91234", "91235"));

        assertThat(generate(both)).isEqualTo(1);

        assertThat(jdbc.queryForObject("SELECT status FROM billing WHERE billing_no=?", String.class, BILL)).isEqualTo("B");
        assertThat(jdbc.queryForList("SELECT billingstatus FROM billingmaster WHERE billing_no=? ORDER BY billingmaster_no",
                String.class, BILL)).containsExactly("B", "B");
    }

    @Test
    void shouldRecordTheClaimAndHtmlOwnersSeparately_whenTheInvoiceHeaderDiffers() throws Exception {
        jdbc.update("UPDATE billingmaster SET practitioner_no='91235' WHERE billingmaster_no=?", MASTER);

        assertThat(generate(CLINIC_WIDE)).isEqualTo(1);

        int id = jdbc.queryForObject("SELECT id FROM billactivity WHERE creator='BC60'", Integer.class);
        var batch = SpringUtils.getBean(BillActivityDao.class).find(id);
        assertThat(batch.getTeleplanMspPractitioners()).containsExactly("91235");
        assertThat(batch.getTeleplanHtmlPractitioners()).containsExactly("91234", "91235");
    }


    @Test
    void shouldCommitCompleteFilesLogsAndStatuses_onceOnRetry() throws Exception {
        jdbc.update("UPDATE billingmaster SET claim_comment='TEST COMMENT' WHERE billingmaster_no=?",MASTER);
        assertThat(generate(CLINIC_WIDE)).isOne();
        assertThat(Files.readString(directory.resolve(FIRST))).startsWith("VS1000010000401")
                .contains("C02000010000402","TEST COMMENT").endsWith("\r\n");
        assertThat(directory.resolve(FIRST+".html")).isNotEmptyFile();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplan_submission_link WHERE billingmaster_no=?", Integer.class, MASTER)).isOne();
        assertThatThrownBy(() -> generate(CLINIC_WIDE)).hasMessage("No eligible claims");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billactivity WHERE creator='BC60'", Integer.class)).isOne();
    }

    @Test
    void shouldRequireSequenceSync_whenUpgradingWithPreviousClaimsButNoCounter() throws Exception {
        assertThat(generate(CLINIC_WIDE)).isOne();
        jdbc.update("UPDATE billing SET status='O' WHERE billing_no=?",BILL);
        jdbc.update("UPDATE billingmaster SET billingstatus='O' WHERE billingmaster_no=?",MASTER);
        jdbc.update("UPDATE property SET name='bc_test_previous_counter' WHERE name='teleplan_sequence'");
        try {
            assertThatThrownBy(() -> generate(CLINIC_WIDE)).hasMessage(TeleplanExportErrors.SEQUENCE_REQUIRED);
            assertThat(directory.resolve(SECOND)).doesNotExist();
            assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("O");
        } finally {
            jdbc.update("UPDATE property SET name='teleplan_sequence' WHERE name='bc_test_previous_counter'");
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldRecoverPublishedFilesWithoutMaskingTheFailure_whenCommitFails(boolean changed) {
        Path claim = directory.resolve(FIRST);
        Path report = directory.resolve(FIRST + ".html");
        var failure = new IllegalStateException("Synthetic commit failure");
        assertThatThrownBy(() -> publisher.publish(directory.toString(), () -> new TeleplanBatchPublisher.Batch(FIRST, "C02", "report", () -> {
            jdbc.update("INSERT INTO billactivity (creator, ohipfilename, htmlfilename) VALUES ('BC60', ?, ?)",
                    FIRST, FIRST + ".html");
            // Fail after both files are visible, while the activity is still uncommitted.
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void beforeCommit(boolean readOnly) {
                    assertThat(claim).isNotEmptyFile();
                    assertThat(report).isNotEmptyFile();
                    if (changed) {
                        try {
                            Files.writeString(claim, "changed after publication");
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    }
                    throw failure;
                }
            });
            return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        }))).isSameAs(failure);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billactivity WHERE creator='BC60'", Integer.class)).isZero();
        if (changed) {
            assertThat(claim).hasContent("changed after publication");
            assertThat(failure.getSuppressed()).singleElement().isInstanceOf(IOException.class)
                    .extracting(Throwable::getMessage).isEqualTo("Teleplan artifact changed; operator review is required");
            assertThatThrownBy(() -> generate(CLINIC_WIDE)).hasMessage("Teleplan artifact changed; operator review is required");
        } else {
            assertThat(failure.getSuppressed()).isEmpty();
            assertThat(claim).doesNotExist();
            assertThat(report).doesNotExist();
        }
    }

    @Test
    void shouldRollBackActivityLogsAndStatuses_whenPublicationFails() throws Exception {
        // An invalid activity ID forces staging to fail after the database writes.
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx", Integer.class);
        assertThatThrownBy(() -> publisher.publish(directory.toString(), () -> new TeleplanBatchPublisher.Batch(FIRST, "C02", "report", () -> {
            jdbc.update("UPDATE billing SET status='B' WHERE billing_no=?", BILL);
            jdbc.update("INSERT INTO log_teleplantx (billingmaster_no,claim) VALUES (?, 'C02')",MASTER);
            return 0;
        }))).hasRootCauseMessage("A batch activity identity is required");
        assertThat(jdbc.queryForObject("SELECT status FROM billing WHERE billing_no=?",String.class,BILL)).isEqualTo("O");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx",Integer.class)).isEqualTo(before);
        assertThat(directory.resolve(FIRST)).doesNotExist();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"", ".html"})
    void shouldLeaveAnExistingFileAlone_whenPublishingACollidingBatch(String suffix) throws Exception {
        Path original = Files.writeString(directory.resolve(FIRST + suffix), "existing");
        assertThatThrownBy(() -> generate(CLINIC_WIDE)).hasMessageContaining("already in use");
        assertThat(original).hasContent("existing");
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("O");
    }

    @Test
    void shouldKeepTheNewerClaimBilled_whenARefusalTargetsTheFirstExport() throws Exception {
        jdbc.update("UPDATE billingmaster SET paymentMethod=1 WHERE billingmaster_no=?", MASTER);
        assertThat(generate(CLINIC_WIDE)).isOne();
        jdbc.update("UPDATE billing SET status='O' WHERE billing_no=?", BILL);
        jdbc.update("UPDATE billingmaster SET billingstatus='O' WHERE billingmaster_no=?", MASTER);
        assertThat(generate(CLINIC_WIDE)).isOne();

        String first = Files.readAllLines(directory.resolve(FIRST)).get(1);
        String second = Files.readAllLines(directory.resolve(SECOND)).get(1);
        assertThat(first.substring(8, 15)).isNotEqualTo(second.substring(8, 15));
        for (String claimLine : java.util.List.of(first, second)) {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx"
                    + " WHERE billingmaster_no=? AND sequence_no=? AND claim=?", Integer.class,
                    MASTER, Integer.parseInt(claimLine.substring(8, 15)), claimLine)).isOne();
        }
        TeleplanC12 delayed = new TeleplanC12();
        delayed.setDataCentre(first.substring(3, 8));
        delayed.setDataSeq(first.substring(8, 15));
        delayed.setPayeeNo(first.substring(15, 20));
        delayed.setPractitionerNo(first.substring(20, 25));
        delayed.setOfficeFolioClaimNo(first.substring(139, 146));
        var refusals = SpringUtils.getBean(TeleplanC12Dao.class);
        assertThatThrownBy(() -> refusals.applyRefusal(delayed))
                .isInstanceOf(TeleplanC12Dao.UnconfirmedRefusalException.class);
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",
                String.class, MASTER)).isEqualTo("B");
        assertThat(refusals.findByOfficeClaimNo(String.valueOf(MASTER))).isEmpty();
    }

    @Test
    void shouldLeaveTheWholeInvoiceOpen_whenTheSecondClaimHasInvalidUnits() {
        jdbc.update("INSERT INTO billingmaster (billingmaster_no,billing_no,billingstatus,service_date,bill_amount,"
                + "billing_unit,payee_no,practitioner_no,datacenter,billing_code,correspondence_code,demographic_no,appointment_no,paymentMethod,claimcode) "
                + "VALUES (?,?,'O','20261101','1.23','0','81234','91234','00001','00100','0',985560,0,1,'C02')", MASTER + 10, BILL);
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx", Integer.class);

        assertThatThrownBy(() -> generate(CLINIC_WIDE))
                .isInstanceOf(IllegalArgumentException.class)
                .satisfies(failure -> assertThat(TeleplanExportErrors.describe(failure))
                        .isEqualTo(new TeleplanExportErrors.Failure(400, "Teleplan billing units must be between 1 and 999")));

        assertThat(jdbc.queryForObject("SELECT status FROM billing WHERE billing_no=?", String.class, BILL)).isEqualTo("O");
        assertThat(jdbc.queryForList("SELECT billingstatus FROM billingmaster WHERE billing_no=?", String.class, BILL))
                .containsExactly("O", "O");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billactivity WHERE creator='BC60'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx", Integer.class)).isEqualTo(before);
        assertThat(directory.resolve(FIRST)).doesNotExist();
    }

    @Test
    void shouldReleaseDatabaseLock_afterGenerationFails() throws Exception {
        assertThatThrownBy(() -> coordinator.generate(() -> { throw new IllegalStateException("synthetic"); }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(coordinator.generate(() -> 42)).isEqualTo(42);
    }

    @Test
    void shouldRefuseConcurrentGeneration_fromAnotherEntryPoint() throws Exception {
        coordinator.generate(() -> {
            assertThatThrownBy(() -> coordinator.generate(() -> 1)).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Another Teleplan export");
            return null;
        });
    }
    private void makeWcbSource() {
        jdbc.update("UPDATE billing SET billingtype='WCB',status='W' WHERE billing_no=?",BILL);
        jdbc.update("INSERT INTO billingservice (service_code,description,value,billingservice_date,region) VALUES ('19950','FAKE-Wcb-6097','12.34','2026-01-01','BC')");
        var saved = postWcb("SaveAndClose", "");
        assertThat(saved.response().getStatus()).isEqualTo(200);
        wcbId = ((Number) saved.request().getAttribute("WCBFormId")).intValue();
        // BillingSaveBillingController stores the link on the claim, never on the clinical form.
        jdbc.update("UPDATE billingmaster SET billing_code='19950',billingstatus='W',wcb_id=? WHERE billingmaster_no=?",wcbId,MASTER);
        assertThat(jdbc.queryForObject("SELECT billing_no FROM wcb WHERE id=?",Integer.class,wcbId)).isZero();
        assertThat(jdbc.queryForObject("SELECT bill_amount FROM wcb WHERE id=?",String.class,wcbId)).isNull();
    }

    private record WcbPost(MockHttpServletRequest request, MockHttpServletResponse response) {}

    /** @param ending what the address of the button has after {@code formwcb} */
    private WcbPost postWcb(String ending, String extraFee) {
        var report = new java.util.HashMap<String, String>();
        // A browser submits empty text controls too.
        for (var answer : WcbReportForm.class.getDeclaredFields()) {
            var field = answer.getAnnotation(org.springframework.web.bind.annotation.BindParam.class);
            if (field != null) report.put(field.value(), "");
        }
        report.putAll(java.util.Map.of("demographic_no", "985560", "w_duration", "0", "w_feeitem", "19950", "w_icd9", "250",
                "w_wcbno", "123", "w_lname", "FAKE", "w_fname", "Worker", "w_pracno", "91234", "w_payeeno", "81234"));
        report.putAll(java.util.Map.of("w_dob", "1980-01-02", "w_servicedate", "2026-11-01", "w_doi", "2026-10-31", "w_extrafeeitem", extraFee));
        var everyRight = mock(SecurityInfoManager.class);
        when(everyRight.hasPrivilege(any(), any(), any(), isNull())).thenReturn(true);
        var reports = new org.springframework.aop.framework.ProxyFactory(
                new WcbReportService(SpringUtils.getBean(OriginalFormTable.class), SpringUtils.getBean(BillingmasterDAO.class)));
        reports.setProxyTargetClass(true);
        reports.addAdvice(new org.springframework.transaction.interceptor.TransactionInterceptor(
                SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class),
                new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()));
        try (var _ = new ClinicSettings().set("billregion", "BC");
             var pages = PageServletFixture.with(everyRight, WcbReportController.class, () -> new WcbReportController(
                     (WcbReportService) reports.getProxy(),
                     mock(WcbReportLoader.class)))) {
            var request = pages.signedIn("POST", "/billing/CA/BC/formwcb" + ending);
            report.forEach(request::setParameter);
            return new WcbPost(request, org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> pages.send(request)));
        }
    }

    @Test
    void shouldHandOffThePersistedLegacyReportAndBothFees_whenSavingAndBillingWithoutAPackage() {
        var saved = postWcb("SaveAndBill", "19951");
        assertThat(saved.response().getStatus()).isEqualTo(200);
        assertThat(saved.response().getForwardedUrl()).startsWith("/billing?newWCBClaim=1&");
        var request = saved.request();
        assertThat(request.getAttribute("icd9")).isEqualTo("250");
        assertThat(request.getAttribute("serviceDate")).isEqualTo("2026-11-01");
        assertThat(request.getAttribute("billingcodes")).isEqualTo(java.util.List.of("19950", "19951"));
        assertThat(jdbc.queryForObject("SELECT id FROM wcb WHERE demographic_no=985560 AND provider_no='999998' "
                + "AND w_feeitem='19950' AND w_extrafeeitem='19951' AND billing_no=0 AND bill_amount IS NULL",
                Integer.class)).isEqualTo(request.getAttribute("WCBFormId"));
    }

    @Test
    void shouldRefuseLegacyBillingHandoff_whenTheChartReferencesAnUnavailableWcbPackage() {
        makeWcbSource();
        byte[] manifest = new byte[32];
        java.util.Arrays.fill(manifest, (byte) 0x7a);
        try {
            jdbc.update("""
                    INSERT INTO native_form_release (form_key, edition, form_release, specification,
                        language_tag, label, access_policy, manifest_sha256, lastUpdateUser)
                    VALUES ('bc-wcb', '1', '1.0.0', '1', 'en', 'FAKE WCB', '{}', ?, 'BC60')
                    """, manifest);
            jdbc.update("""
                    INSERT INTO native_form_ledger (native_table, demographic_no, record_id, form_key, edition,
                        manifest_sha256, origin, security_no, provider_no, editor_id, source_id, command_sha256, lastUpdateUser)
                    VALUES ('wcb', 985560, ?, 'bc-wcb', '1', ?, 'MOUNTED', 60, 'BC60', ?, 0, ?, 'BC60')
                    """, wcbId, manifest, java.util.UUID.randomUUID().toString(), manifest);
            var refused = postWcb("SaveAndBill", "19951");
            assertThat(refused.response().getStatus()).isEqualTo(409);
            assertThat(refused.request().getAttribute("WCBFormId")).isNull();
            assertThat(refused.request().getAttribute("billingcodes")).isNull();
            assertThat(jdbc.queryForObject("SELECT id FROM wcb WHERE demographic_no=985560", Integer.class))
                    .isEqualTo(wcbId);
            assertThat(jdbc.queryForObject("SELECT wcb_id FROM billingmaster WHERE billingmaster_no=?",
                    Integer.class, MASTER)).isEqualTo(wcbId);
        } finally {
            jdbc.update("DELETE FROM native_form_ledger WHERE native_table='wcb' AND demographic_no=985560 AND record_id=?",
                    wcbId);
            jdbc.update("DELETE FROM native_form_release WHERE form_key='bc-wcb' AND manifest_sha256=?",
                    manifest);
            SpringUtils.getBean(io.github.carlos_emr.carlos.form.engine.store.RecordDirectory.class).forgetWritten();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldHoldSourceLocksUntilPublicationEnds_evenForInvoiceLinkedForms(boolean legacy) throws Exception {
        makeWcbSource();
        if (legacy) {
            jdbc.update("UPDATE wcb SET billing_no=? WHERE id=?", BILL, wcbId);
            jdbc.update("UPDATE billingmaster SET wcb_id=NULL WHERE billingmaster_no=?", MASTER);
        }
        // A second physical connection probes each row after rendering, before any status update.
        try (var other = dataSource.getConnection()) {
            other.setAutoCommit(false);
            try (var invoice = other.prepareStatement("SELECT status FROM billing WHERE billing_no=? FOR UPDATE NOWAIT");
                 var claim = other.prepareStatement("SELECT billing_unit FROM billingmaster WHERE billingmaster_no=? FOR UPDATE NOWAIT");
                 var form = other.prepareStatement("SELECT w_clinicinfo FROM wcb WHERE id=? FOR UPDATE NOWAIT")) {
                invoice.setInt(1, BILL);
                claim.setInt(1, MASTER);
                form.setInt(1, wcbId);
                var abort = new IllegalStateException("abort after rendering");
                assertThatThrownBy(() -> publisher.publish(directory.toString(), () -> {
                    assertThat(build(false).getNumClaims()).isOne();
                    for (var probe : java.util.List.of(invoice, claim, form)) {
                        assertThatThrownBy(probe::executeQuery).isInstanceOfSatisfying(java.sql.SQLException.class,
                                busy -> assertThat(busy.getErrorCode()).isEqualTo(1205));
                    }
                    throw abort;
                })).isSameAs(abort);
                for (var probe : java.util.List.of(invoice, claim, form)) {
                    try (var rows = probe.executeQuery()) {
                        assertThat(rows.next()).isTrue();
                    }
                }
            } finally {
                other.rollback();
            }
        }
        jdbc.update("UPDATE billingmaster SET billing_unit='2' WHERE billingmaster_no=?", MASTER);
        assertThat(generate(CLINIC_WIDE)).isOne();
        String line = Files.readAllLines(directory.resolve(FIRST)).get(1);
        assertThat(line.substring(41, 44)).isEqualTo("002");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"19950", "19951"})
    void shouldPublishTheCorrectedWorkSafeClaim_afterTheFormAndUnitsCommit(String fee) throws Exception {
        makeWcbSource();
        var patients = mock(io.github.carlos_emr.carlos.managers.DemographicManager.class);
        var worker = new io.github.carlos_emr.carlos.commn.model.Demographic(985560, "Worker", "FAKE");
        worker.setHin("9012372173");
        worker.setYearOfBirth("1980");
        worker.setMonthOfBirth("01");
        worker.setDateOfBirth("02");
        worker.setCity("Victoria");
        when(patients.getDemographic(any(), eq("985560"))).thenReturn(worker);
        var everyRight = mock(SecurityInfoManager.class);
        when(everyRight.hasPrivilege(any(), any(), any(), isNull())).thenReturn(true);
        var corrections = new org.springframework.aop.framework.ProxyFactory(newController(WcbCorrectionService.class, patients));
        corrections.setProxyTargetClass(true);
        corrections.addAdvice(new org.springframework.transaction.interceptor.TransactionInterceptor(
                SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class),
                new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()));
        try (var _ = new ClinicSettings().set("billregion", "BC");
             var pages = PageServletFixture.with(everyRight, WcbCorrectionController.class, () -> new WcbCorrectionController(
                     mock(WcbCorrectionLoader.class), (WcbCorrectionService) corrections.getProxy(), everyRight))) {
            var request = pages.signedIn("POST", "/billing/CA/BC/billingTeleplanCorrectionWCBSave");
            java.util.Map.of("id", String.valueOf(MASTER), "billingNo", String.valueOf(BILL), "correctionFormId", String.valueOf(wcbId),
                    "status", "W", "providerNo", "91234", "billingUnit", "2", "w_feeitem", fee).forEach(request::setParameter);
            java.util.Map.of("w_duration", "1", "w_doi", "2026-10-31", "w_servicedate", "2026-11-02", "w_icd9", "724")
                    .forEach(request::setParameter);
            String correctionVersion = LegacyBillingCorrectionVersion.bcWcbCorrection(
                    SpringUtils.getBean(BillingmasterDAO.class).getBillingmaster(MASTER),
                    wcbId,
                    SpringUtils.getBean(WcbDao.class).find(wcbId));
            request.setParameter("correctionVersion", correctionVersion);
            assertThat(pages.send(request).getStatus()).isEqualTo(302);
        }

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wcb WHERE id=? AND w_servicedate='2026-11-02' "
                + "AND w_icd9='724'", Integer.class, wcbId)).isOne();
        assertThat(jdbc.queryForObject("SELECT w_feeitem FROM wcb WHERE id=?", String.class, wcbId)).isEqualTo(fee);
        assertThat(jdbc.queryForObject("SELECT billing_code FROM billingmaster WHERE billingmaster_no=?", String.class, MASTER))
                .isEqualTo(fee);
        assertThat(build(true).getHtmlFile()).contains("20261102", "724", fee);
        assertThat(generate(CLINIC_WIDE)).isOne();
        var claim = Files.readAllLines(directory.resolve(FIRST)).get(1);
        assertThat(claim.substring(41, 44)).isEqualTo("002");
        assertThat(claim.substring(51, 56)).isEqualTo(fee);
        assertThat(claim.substring(56, 63)).isEqualTo("0001234");
        assertThat(claim.substring(64, 72)).isEqualTo("20261102");
        assertThat(claim.substring(76, 81)).isEqualTo("724  ");
    }

    @Test
    void shouldUseTheActualClaimIdAndAmount_forWcbExport() throws Exception {
        makeWcbSource();
        assertThat(generate(CLINIC_WIDE)).isEqualTo(1);
        assertThat(Files.readString(directory.resolve(FIRST))).contains(String.valueOf(MASTER),"0001234");
        assertThat(jdbc.queryForObject("SELECT total FROM billactivity WHERE creator='BC60'",String.class)).isEqualTo("12.34");
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("B");
    }

    private io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanSubmission build(boolean preview) {
        var patients = mock(io.github.carlos_emr.carlos.managers.DemographicManager.class);
        var patient=new io.github.carlos_emr.carlos.commn.model.Demographic();
        patient.setFirstName("FAKE"); patient.setLastName("Worker"); patient.setSex("M"); patient.setHin("9012372173");
        when(patients.getDemographic(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(patient);
        var writer = new io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanFileWriter(
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO.class),
                patients,
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.BillingDao.class),
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao.class),
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class),
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.PropertyDao.class));
        var provider = mock(io.github.carlos_emr.carlos.providers.data.ProviderData.class);
        when(provider.getOhip_no()).thenReturn("91234");
        return writer.getSubmission(null,preview,new io.github.carlos_emr.carlos.providers.data.ProviderData[]{provider},"00001");
    }

    @Test
    void shouldKeepAmbiguousWcbInvoicesPending_whenTwoFeeLinesShareAnInvoice() {
        makeWcbSource();
        jdbc.update("UPDATE billing SET appointment_no=0,clinic_no=0 WHERE billing_no=?", BILL);
        jdbc.update("UPDATE billingmaster SET demographic_no=985560,appointment_no=0,paymentMethod=0 WHERE billingmaster_no=?", MASTER);
        jdbc.update("INSERT INTO billingmaster (billingmaster_no,billing_no,billingstatus,demographic_no,appointment_no,paymentMethod,service_date,bill_amount,billing_unit,wcb_id) "
                + "VALUES (?,?,'W',985560,0,0,'20261101','50','1',?)", MASTER+10, BILL, wcbId);
        var statuses = "SELECT billingstatus FROM billingmaster WHERE billing_no=? ORDER BY billingmaster_no";
        var original = jdbc.queryForList(statuses, String.class, BILL);
        assertThat(original).containsExactly("W", "W");
        assertThatThrownBy(() -> generate(CLINIC_WIDE)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A WCB invoice must have one open form and one eligible claim");
        assertThat(jdbc.queryForObject("SELECT status FROM billing WHERE billing_no=?", String.class, BILL)).isEqualTo("W");
        assertThat(jdbc.queryForList(statuses, String.class, BILL)).isEqualTo(original);
    }

    @Test
    void shouldPublishNoClaim_whenAWcbInvoiceHasNoOpenLine() throws Exception {
        makeWcbSource();
        jdbc.update("UPDATE billing SET appointment_no=0,clinic_no=0 WHERE billing_no=?", BILL);
        jdbc.update("UPDATE billingmaster SET demographic_no=985560,appointment_no=0,paymentMethod=0,billingstatus='B' WHERE billingmaster_no=?", MASTER);
        var submission = build(true);
        assertThat(submission.getNumClaims()).isZero();
        assertThat(submission.getMspFile()).doesNotContain(String.valueOf(MASTER));
        // No section contributed a claim, so the HTML report names no practitioner either.
        assertThat(submission.getCoveredPractitioners()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?", String.class, MASTER)).isEqualTo("B");
    }

    @Test
    void shouldKeepTheWcbInvoicePending_whenItsLinkedFormIsMissing() {
        makeWcbSource();
        jdbc.update("UPDATE billing SET appointment_no=0,clinic_no=0 WHERE billing_no=?", BILL);
        jdbc.update("UPDATE billingmaster SET demographic_no=985560,appointment_no=0,paymentMethod=0,wcb_id=2147483647 WHERE billingmaster_no=?", MASTER);
        assertThatThrownBy(() -> generate(CLINIC_WIDE)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A WCB invoice must have one open form and one eligible claim");
        assertThat(jdbc.queryForObject("SELECT status FROM billing WHERE billing_no=?", String.class, BILL)).isEqualTo("W");
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?", String.class, MASTER)).isEqualTo("W");
    }

    @Test
    void shouldKeepWcbClaimsPending_whenTheFormAndClaimFeeCodesDisagree() {
        makeWcbSource(); jdbc.update("UPDATE wcb SET w_feeitem='19951' WHERE id=?",wcbId);
        assertThatThrownBy(() -> generate(CLINIC_WIDE)).isInstanceOf(IllegalArgumentException.class);
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("W");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billactivity WHERE creator='BC60'",Integer.class)).isZero();
        assertThat(directory.resolve(FIRST)).doesNotExist();
    }

    @Test
    void shouldRetainLegacyInvoiceLinkedForms_whenNoClaimSideLinkWasStored() throws Exception {
        makeWcbSource();
        jdbc.update("UPDATE wcb SET billing_no=?,status='O' WHERE id=?",BILL,wcbId);
        jdbc.update("UPDATE billingmaster SET wcb_id=NULL WHERE billingmaster_no=?",MASTER);
        assertThat(generate(CLINIC_WIDE)).isEqualTo(1);
        assertThat(Files.readString(directory.resolve(FIRST))).contains(String.valueOf(MASTER),"0001234");
    }

    @Test
    void shouldRefuseAmbiguousLegacyForms_withoutChoosingOneOrMarkingTheClaim() {
        makeWcbSource();
        jdbc.update("UPDATE wcb SET billing_no=?,status='O' WHERE id=?",BILL,wcbId);
        jdbc.update("UPDATE billingmaster SET wcb_id=0 WHERE billingmaster_no=?",MASTER);
        jdbc.update("INSERT INTO wcb (billing_no,demographic_no,provider_no,bill_amount,w_feeitem,status,formCreated,formEdited) "
                + "VALUES (?,985560,'0',NULL,'19950','O',NOW(),NOW())",BILL);
        assertThatThrownBy(() -> generate(CLINIC_WIDE)).isInstanceOf(IllegalArgumentException.class);
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("W");
        assertThat(directory.resolve(FIRST)).doesNotExist();
    }

    @Test
    void shouldRefuseBrokenExplicitLinks_withoutFallingBackToAnUnrelatedLegacyForm() {
        makeWcbSource();
        jdbc.update("UPDATE wcb SET billing_no=?,status='O' WHERE id=?",BILL,wcbId);
        jdbc.update("UPDATE billingmaster SET wcb_id=2147483647 WHERE billingmaster_no=?",MASTER);
        assertThatThrownBy(() -> generate(CLINIC_WIDE)).isInstanceOf(IllegalArgumentException.class);
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("W");
        assertThat(directory.resolve(FIRST)).doesNotExist();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"closed", "other invoice", "blank fee"})
    void shouldLeaveAnInvalidLinkedFormPending_whenTheClaimIsOpen(String problem) {
        makeWcbSource();
        switch (problem) {
            case "closed" -> jdbc.update("UPDATE wcb SET status='B' WHERE id=?", wcbId);
            case "other invoice" -> jdbc.update("UPDATE wcb SET billing_no=? WHERE id=?", BILL + 1, wcbId);
            case "blank fee" -> jdbc.update("UPDATE billingmaster SET billing_code='' WHERE billingmaster_no=?", MASTER);
            default -> throw new AssertionError("Unknown WCB fixture " + problem);
        }
        assertThatThrownBy(() -> generate(CLINIC_WIDE)).isInstanceOf(IllegalArgumentException.class);
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?", String.class, MASTER)).isEqualTo("W");
        assertThat(directory.resolve(FIRST)).doesNotExist();
    }

    @Test
    void shouldStartAtOne_whenThereIsNoPriorExportOrSequence() throws Exception {
        jdbc.update("UPDATE property SET name='bc_test_previous_counter' WHERE name='teleplan_sequence'");
        try {
            assertThat(generate(CLINIC_WIDE)).isOne();
            assertThat(Files.readString(directory.resolve(FIRST))).startsWith("VS1000010000001");
            assertThat(jdbc.queryForObject("SELECT value FROM property WHERE name='teleplan_sequence'", String.class)).isEqualTo("2");
        } finally {
            jdbc.update("DELETE FROM property WHERE name='teleplan_sequence'");
            jdbc.update("UPDATE property SET name='teleplan_sequence' WHERE name='bc_test_previous_counter'");
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings={"bad", "12.345", "100000.00", "-1.00", "1e3"})
    void shouldRefuseUnrepresentableAmounts_withoutPublishingOrMarkingBilled(String amount) {
        jdbc.update("UPDATE billingmaster SET bill_amount=? WHERE billingmaster_no=?", amount, MASTER);
        assertThatThrownBy(() -> generate(CLINIC_WIDE)).isInstanceOf(IllegalArgumentException.class);
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("O");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billactivity WHERE creator='BC60'",Integer.class)).isZero();
        assertThat(directory.resolve(FIRST)).doesNotExist();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans={false,true})
    void shouldEncodeDecimalDollarsAsExactCents_andKeepTheActivityTotalConsistent(boolean wcb) throws Exception {
        if (wcb) {
            makeWcbSource();
            jdbc.update("UPDATE wcb SET bill_amount='12.3' WHERE id=?",wcbId);
        }
        jdbc.update("UPDATE billingmaster SET bill_amount='12.3' WHERE billingmaster_no=?",MASTER);
        assertThat(generate(CLINIC_WIDE)).isEqualTo(1);
        assertThat(Files.readString(directory.resolve(FIRST))).contains("0001230");
        assertThat(jdbc.queryForObject("SELECT total FROM billactivity WHERE creator='BC60'",String.class)).isEqualTo("12.30");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"bad", "12.345", "100000.00"})
    void shouldListInvalidClaimsAndKeepSimulating_withoutMutatingBilling(String amount) throws Exception {
        jdbc.update("UPDATE billingmaster SET bill_amount=? WHERE billingmaster_no=?",amount,MASTER);
        var preview = build(true);
        assertThat(preview.getHtmlFile()).contains(String.valueOf(MASTER));
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("O");
        assertThat(preview.getNumClaims()).isZero();
    }

    @Test
    void shouldLeaveTheClaimOpenAndSequenceUntouched_whenTheIcbcCheckDigitIsWrong() throws Exception {
        jdbc.update("UPDATE billing SET billingtype='ICBC' WHERE billing_no=?", BILL);
        jdbc.update("UPDATE billingmaster SET icbc_claim_no='L1005214' WHERE billingmaster_no=?", MASTER);
        var preview = build(true);
        assertThat(preview.getHtmlFile()).contains("P62", "billingmaster_no=" + MASTER);
        assertThat(preview.getMspFile()).doesNotContain("C02");
        assertThatThrownBy(() -> generate(CLINIC_WIDE)).hasMessage(TeleplanExportErrors.INVALID_ICBC_NUMBER);
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?", String.class, MASTER))
                .isEqualTo("O");
        assertThat(jdbc.queryForObject("SELECT status FROM billing WHERE billing_no=?", String.class, BILL)).isEqualTo("O");
        assertThat(jdbc.queryForObject("SELECT value FROM property WHERE name='teleplan_sequence'", String.class)).isEqualTo("400");
        assertThat(directory.resolve(FIRST)).doesNotExist();

        jdbc.update("UPDATE billingmaster SET icbc_claim_no='LU005213' WHERE billingmaster_no=?", MASTER);
        assertThat(generate(CLINIC_WIDE)).isOne();
        assertThat(Files.readString(directory.resolve(FIRST)))
                .contains("VS1000010000401", "C02000010000402", "LU005213").doesNotContain("L1005214");
    }

    @Test
    void shouldLinkIncompleteWorkSafeReports_withoutPublishingOrMarkingBilled() throws Exception {
        makeWcbSource();
        jdbc.update("UPDATE wcb SET w_feeitem='19937',w_reporttype='P',w_problem=NULL,w_clinicinfo=NULL WHERE id=?", wcbId);
        jdbc.update("UPDATE billingmaster SET billing_code='19937' WHERE billingmaster_no=?", MASTER);
        var preview = build(true);
        assertThat(preview.getHtmlFile()).contains("Invoice " + BILL, "Incomplete WCB report",
                "billingTeleplanCorrectionWCB?billing_no=" + MASTER);
        assertThat(preview.getMspFile()).doesNotContain("C02", "N01");
        assertThat(preview.getNumClaims()).isZero();
        assertThatThrownBy(() -> generate(CLINIC_WIDE)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Incomplete WCB report");
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?", String.class, MASTER))
                .isEqualTo("W");
        assertThat(jdbc.queryForObject("SELECT status FROM billing WHERE billing_no=?", String.class, BILL)).isEqualTo("W");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx WHERE log_no>?", Integer.class, previousLog)).isZero();
        assertThat(jdbc.queryForObject("SELECT value FROM property WHERE name='teleplan_sequence'", String.class))
                .isEqualTo("400");
        assertThat(directory.resolve(FIRST)).doesNotExist();
    }

    @Test
    void shouldListWcbLinkProblemsInSimulation_withoutAbortingThePreview() throws Exception {
        makeWcbSource();
        jdbc.update("UPDATE billingmaster SET wcb_id=0 WHERE billingmaster_no=?",MASTER);
        var preview = build(true);
        assertThat(preview.getHtmlFile()).contains("one open form");
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("W");
    }

    @Test
    void shouldExportAnAdditionalWcbFee_fromTheClaimWithoutDuplicatingFormNotes() throws Exception {
        makeWcbSource();
        jdbc.update("UPDATE wcb SET w_extrafeeitem='19951',formNeeded=1 WHERE id=?",wcbId);
        jdbc.update("UPDATE billingmaster SET billing_code='19951',bill_amount='7.25' WHERE billingmaster_no=?",MASTER);
        assertThat(generate(CLINIC_WIDE)).isEqualTo(1);
        String file=Files.readString(directory.resolve(FIRST));
        assertThat(file).contains("19951","0000725").doesNotContain("N01");
        assertThat(jdbc.queryForObject("SELECT total FROM billactivity WHERE creator='BC60'",String.class)).isEqualTo("7.25");
    }


}
