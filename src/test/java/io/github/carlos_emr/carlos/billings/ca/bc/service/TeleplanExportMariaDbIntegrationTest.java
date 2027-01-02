/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanC12;
import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billings.ca.bc.administration.TeleplanCorrectionActionWCB2Action;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.DownloadBilling2Action;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.GenerateTeleplanFile2Action;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.sql.DataSource;
import org.apache.struts2.ActionContext;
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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** File writer, scoped publication, rollback and database generation lock contracts. @since 2026-11-09 */
@Tag("integration") @Tag("dao") @Tag("mariadb-native")
@EnabledIfEnvironmentVariable(named="CARLOS_TEST_MARIADB_DAO", matches="true")
@EnabledIfEnvironmentVariable(named="CARLOS_TEST_MARIADB_SCHEMA", matches="flyway")
@EnabledIfEnvironmentVariable(named="CARLOS_TEST_MARIADB_PROVINCE", matches="bc")
@ContextConfiguration(inheritLocations=false, locations="classpath:test-bc-live-export-context.xml")
@Transactional(propagation=Propagation.NOT_SUPPORTED)
class TeleplanExportMariaDbIntegrationTest extends CarlosTestBase {
    @Autowired @org.springframework.beans.factory.annotation.Qualifier("billingmasterDAO") BillingmasterDAO masters;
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
        new io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanSequenceDAO().saveUpdateSequence(400);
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
            jdbc.update("DELETE FROM demographic WHERE demographic_no=985560 AND last_name='FAKE-8007'");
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
                        String.valueOf(batchNumber), "BC60");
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
        var generate = new MockHttpServletRequest("POST", "/billing/CA/BC/GenerateTeleplanFile");
        generate.setParameter("providers", "91234");
        LoggedInInfo.setLoggedInInfoIntoSession(generate.getSession(), login);
        var generated = new MockHttpServletResponse();
        var previous = ActionContext.getContext();
        ActionContext.of().withServletRequest(generate).withServletResponse(generated).bind();
        try {
            var action = new GenerateTeleplanFile2Action();
            ReflectionTestUtils.setField(action, "securityInfoManager", security);
            assertThat(action.execute()).isEqualTo("success");
            assertThat(generated.getStatus()).isEqualTo(200);
            assertThat(generate.getAttribute("error")).isNull();
            var batch = jdbc.queryForMap("SELECT provideroHipNo, ohipFilename, htmlFilename, "
                    + "teleplan_msp_practitioners, teleplan_html_practitioners FROM billactivity WHERE creator='BC60'");
            assertThat(batch).containsEntry("provideroHipNo", "91234");
            assertThat(batch).containsEntry("teleplan_msp_practitioners", "91234");
            assertThat(batch).containsEntry("teleplan_html_practitioners", "91234");

            var downloads = new DownloadBilling2Action(security, SpringUtils.getBean(BillActivityDao.class),
                    SpringUtils.getBean(ProviderDataDao.class));
            for (String type : java.util.List.of("msp", "html")) {
                var request = new MockHttpServletRequest("GET", "/billing/CA/BC/DownloadBilling");
                request.setSession(generate.getSession());
                request.setParameter("type", type);
                request.setParameter("filename", (String) batch.get(type.equals("msp") ? "ohipFilename" : "htmlFilename"));
                var response = new MockHttpServletResponse();
                ActionContext.of().withServletRequest(request).withServletResponse(response).bind();

                downloads.execute();

                assertThat(response.getStatus()).isEqualTo(200);
                assertThat(response.getContentAsByteArray()).isNotEmpty();
            }
        } finally {
            if (previous == null) ActionContext.clear(); else previous.bind();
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
        var saved = postWcb("saveAndClose", "");
        assertThat(saved.response().getStatus()).isEqualTo(200);
        assertThat(saved.result()).isEqualTo("saveAndClose");
        wcbId = ((Number) saved.request().getAttribute("WCBFormId")).intValue();
        // BillingSaveBilling2Action stores the link on the claim, never on the clinical form.
        jdbc.update("UPDATE billingmaster SET billing_code='19950',billingstatus='W',wcb_id=? WHERE billingmaster_no=?",wcbId,MASTER);
        assertThat(jdbc.queryForObject("SELECT billing_no FROM wcb WHERE id=?",Integer.class,wcbId)).isZero();
        assertThat(jdbc.queryForObject("SELECT bill_amount FROM wcb WHERE id=?",String.class,wcbId)).isNull();
    }

    private record WcbPost(String result, MockHttpServletRequest request, MockHttpServletResponse response) {}

    private WcbPost postWcb(String operation, String extraFee) {
        return postWcb(operation, extraFee, null);
    }

    private WcbPost postWcb(String operation, String extraFee, MockHttpServletRequest previousPost) {
        var request = new MockHttpServletRequest("POST","/billing/CA/BC/formwcb");
        var response = new MockHttpServletResponse();
        if (previousPost == null) {
            request.getSession().setAttribute("user", "BC60");
            request.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(request.getSession(),
                    FormSubmissionGuard.Scope.WCB_REPORT_ADD, "985560"));
        } else {
            request.setSession(previousPost.getSession());
            request.setParameter(FormSubmissionGuard.PARAMETER, previousPost.getParameter(FormSubmissionGuard.PARAMETER));
        }
        request.setParameter("demographic_no", "985560");
        request.setParameter(operation, "true");
        var login = mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        io.github.carlos_emr.carlos.utility.LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(),login);
        var previous=org.apache.struts2.ActionContext.getContext();
        org.apache.struts2.ActionContext.of().withServletRequest(request).withServletResponse(response).bind();
        try {
            var action=new io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.WCBAction22Action();
            var security = mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
            when(security.hasPrivilege(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.eq("_billing"),
                    org.mockito.ArgumentMatchers.eq("w"),org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
            when(security.hasPrivilege(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.eq("_billing"),
                    org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.eq("985560"))).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(login, 985560)).thenReturn(true);
            org.springframework.test.util.ReflectionTestUtils.setField(action,"securityInfoManager",security);
            // A browser submits empty text controls too; leave none of the form's String
            // fields null merely because this integration fixture binds without a browser.
            for (var setter : action.getClass().getMethods()) {
                if (setter.getName().startsWith("setW_") && java.util.Arrays.equals(setter.getParameterTypes(),new Class<?>[]{String.class})) {
                    org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> setter.invoke(action,""));
                }
            }
            action.setDemographic_no("985560"); action.setW_duration("0"); action.setW_feeitem("19950");
            action.setW_icd9("250"); action.setW_wcbno("123"); action.setW_lname("FAKE"); action.setW_fname("Worker");
            action.setW_pracno("91234"); action.setW_payeeno("81234");
            action.setW_dob("1980-01-02"); action.setW_servicedate("2026-11-01"); action.setW_doi("2026-10-31");
            action.setW_extrafeeitem(extraFee);
            return new WcbPost(org.junit.jupiter.api.Assertions.assertDoesNotThrow(action::execute), request, response);
        } finally {
            if(previous==null) org.apache.struts2.ActionContext.clear(); else previous.bind();
        }
    }

    @Test
    void shouldHandOffThePersistedLegacyReportAndBothFees_whenSavingAndBillingWithoutAPackage() {
        var saved = postWcb("saveandbill", "19951");
        assertThat(saved.response().getStatus()).isEqualTo(200);
        assertThat(saved.result()).isEqualTo("newbill");
        var request = saved.request();
        assertThat(request.getAttribute("icd9")).isEqualTo("250");
        assertThat(request.getAttribute("serviceDate")).isEqualTo("2026-11-01");
        assertThat(request.getAttribute("billingcodes")).isEqualTo(java.util.List.of("19950", "19951"));
        assertThat(jdbc.queryForObject("SELECT id FROM wcb WHERE demographic_no=985560 AND provider_no='BC60' "
                + "AND w_feeitem='19950' AND w_extrafeeitem='19951' AND billing_no=0 AND bill_amount IS NULL",
                Integer.class)).isEqualTo(request.getAttribute("WCBFormId"));
    }

    @Test
    void shouldHandOffOnePersistedReport_whenSaveAndBillIsRepeated() {
        var first = postWcb("saveandbill", "19951");
        assertThat(first.result()).isEqualTo("newbill");
        var repeat = postWcb("saveandbill", "19951", first.request());

        assertThat(repeat.result()).isEqualTo("newbill");
        assertThat(repeat.request().getAttribute("billingcodes")).isEqualTo(java.util.List.of("19950", "19951"));
        assertThat(repeat.request().getAttribute("WCBFormId")).isEqualTo(first.request().getAttribute("WCBFormId"));
        assertThat(jdbc.queryForObject("SELECT id FROM wcb WHERE demographic_no=985560", Integer.class))
                .isEqualTo(first.request().getAttribute("WCBFormId"));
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
            var refused = postWcb("saveandbill", "19951");
            assertThat(refused.result()).isEqualTo(org.apache.struts2.ActionSupport.NONE);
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
        assertThat(correctWcb(openWcb(), fee, "FAKE diagnosis", "1")).isEqualTo(302);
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
    void shouldPreserveTheFirstCorrection_whenASecondClerkSavesAnOlderReport() throws Exception {
        makeWcbSource();
        String opened = openWcb();
        assertThat(correctWcb(opened, "19950", "FAKE diagnosis A", "1")).isEqualTo(302);
        String history = "SELECT COUNT(*) FROM billing_history WHERE billingmaster_no=?";
        int entries = jdbc.queryForObject(history, Integer.class, MASTER);

        assertThat(correctWcb(opened, "19950", "FAKE stale", "2")).isEqualTo(409);

        assertThat(jdbc.queryForObject("SELECT w_diagnosis FROM wcb WHERE id=?", String.class, wcbId))
                .isEqualTo("FAKE diagnosis A");
        assertThat(jdbc.queryForObject("SELECT w_duration + 0 FROM wcb WHERE id=?", Integer.class, wcbId)).isOne();
        assertThat(jdbc.queryForObject(history, Integer.class, MASTER)).isEqualTo(entries);
        assertThat(correctWcb(displayedVersion(), "19950", "FAKE diagnosis A", "2")).isEqualTo(302);
    }

    @Test
    void shouldKeepCompanionUnits_whenAnotherClerkEditsTheOtherLineOfTheInvoice() throws Exception {
        makeWcbSource();
        jdbc.update("INSERT INTO billingmaster (billingmaster_no, billing_no, demographic_no, billing_unit, billing_code) "
                + "VALUES (?, ?, 985560, '1', '19937')", MASTER + 10, BILL);
        String opened = openWcb();
        jdbc.update("UPDATE billingmaster SET billing_unit='3' WHERE billingmaster_no=?", MASTER + 10);

        assertThat(correctWcb(opened, "19950", "FAKE correction", "1")).isEqualTo(302);

        assertThat(jdbc.queryForList("SELECT billing_unit FROM billingmaster WHERE billing_no=? ORDER BY billingmaster_no",
                String.class, BILL)).containsExactly("2", "3");
    }

    @Test
    void shouldApplyAnAdjustmentOnlyOnce_whenReplayedWithinTheSameReportTimestamp() throws Exception {
        makeWcbSource();
        assertThat(correctWcb(openWcb(), "19950", "FAKE diagnosis", "1")).isEqualTo(302);
        String opened = displayedVersion();
        var edited = jdbc.queryForObject("SELECT formEdited FROM wcb WHERE id=?", java.sql.Timestamp.class, wcbId);

        assertThat(correctWcb(opened, "19950", "FAKE diagnosis", "1", "2.75")).isEqualTo(302);
        // Simulate two saves within one DATETIME tick without depending on the test clock.
        jdbc.update("UPDATE wcb SET formEdited=? WHERE id=?", edited, wcbId);
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",
                String.class, MASTER)).isEqualTo("W");

        assertThat(correctWcb(opened, "19950", "FAKE diagnosis", "1", "2.75")).isEqualTo(409);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billing_history WHERE billingmaster_no=? "
                + "AND amount_received='2.75'", Integer.class, MASTER)).isOne();
    }

    private String openWcb() {
        jdbc.update("INSERT INTO demographic (demographic_no, first_name, last_name, lastUpdateDate) "
                + "VALUES (985560, 'Worker', 'FAKE-8007', NOW())");
        return displayedVersion();
    }

    private String displayedVersion() {
        return BillingmasterDAO.WcbCorrection.fromDisplay(masters.select_user_bill_report_wcb(MASTER).getFirst()).version();
    }

    private int correctWcb(String version, String fee, String diagnosis, String duration) throws Exception {
        return correctWcb(version, fee, diagnosis, duration, "");
    }

    private int correctWcb(String version, String fee, String diagnosis, String duration, String adjustment) throws Exception {
        var request = new MockHttpServletRequest("POST", "/billing/CA/BC/billingTeleplanCorrectionWCB");
        request.setParameter("id", String.valueOf(MASTER));
        request.setParameter("billingNo", String.valueOf(BILL));
        request.setParameter("correctionFormId", String.valueOf(wcbId));
        request.setParameter("correctionVersion", version);
        request.setParameter("w_feeitem", fee);
        request.setParameter("submit", "Submit");
        var response = new MockHttpServletResponse();
        var login = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(login, "_admin.billing", "w", null)).thenReturn(true);
        var patients = mock(io.github.carlos_emr.carlos.managers.DemographicManager.class);
        var worker = new io.github.carlos_emr.carlos.commn.model.Demographic(985560, "Worker", "FAKE");
        worker.setHin("9012372173");
        worker.setYearOfBirth("1980");
        worker.setMonthOfBirth("01");
        worker.setDateOfBirth("02");
        worker.setCity("Victoria");
        when(patients.getDemographic(login, "985560")).thenReturn(worker);
        var previous = ActionContext.getContext();
        ActionContext.of().withServletRequest(request).withServletResponse(response).bind();
        try {
            var action = new TeleplanCorrectionActionWCB2Action();
            ReflectionTestUtils.setField(action, "securityInfoManager", security);
            ReflectionTestUtils.setField(action, "demographicManager", patients);
            action.setStatus("W");
            action.setProviderNo("91234");
            action.setBillingUnit("2");
            action.setW_feeitem(fee);
            action.setAdjAmount(adjustment);
            action.setW_diagnosis(diagnosis);
            action.setW_rphysician("Y");
            action.setW_duration(duration);
            action.setW_doi("2026-10-31");
            action.setW_servicedate("2026-11-02");
            action.setW_icd9("724");
            action.execute();
            return response.getStatus();
        } finally {
            if (previous == null) ActionContext.clear(); else previous.bind();
        }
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
        var writer=new io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanFileWriter();
        writer.setBillingmasterDAO(io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO.class));
        var patients = mock(io.github.carlos_emr.carlos.managers.DemographicManager.class);
        var patient=new io.github.carlos_emr.carlos.commn.model.Demographic();
        patient.setFirstName("FAKE"); patient.setLastName("Worker"); patient.setSex("M"); patient.setHin("9012372173");
        when(patients.getDemographic(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(patient);
        writer.setDemographicManager(patients);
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
