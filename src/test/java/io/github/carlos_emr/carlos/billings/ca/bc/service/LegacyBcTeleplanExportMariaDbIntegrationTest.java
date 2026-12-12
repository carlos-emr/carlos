/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanC12;
import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.DownloadBilling2Action;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.GenerateTeleplanFile2Action;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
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
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Live generator transaction and cross-entry-point lock contracts. @since 2026-11-09 */
@Tag("integration") @Tag("dao") @Tag("mariadb-native")
@EnabledIfEnvironmentVariable(named="CARLOS_TEST_MARIADB_DAO", matches="true")
@EnabledIfEnvironmentVariable(named="CARLOS_TEST_MARIADB_SCHEMA", matches="flyway")
@EnabledIfEnvironmentVariable(named="CARLOS_TEST_MARIADB_PROVINCE", matches="bc")
@ContextConfiguration(inheritLocations=false, locations="classpath:test-bc-live-export-context.xml")
@Transactional(propagation=Propagation.NOT_SUPPORTED)
class LegacyBcTeleplanExportMariaDbIntegrationTest extends CarlosTestBase {
    @Autowired LegacyBcTeleplanExportService service;
    @Autowired TeleplanExportCoordinator coordinator;
    @Autowired DataSource dataSource;
    @Autowired CacheManager cacheManager;
    @TempDir Path directory;
    JdbcTemplate jdbc;
    String previousHome;
    String previousCenter;
    int wcbId;
    private static final int BILL=9556001;
    private static final int MASTER=9556002;
    /** The scope of an unrestricted billing administrator; scoped refusals are tested separately. */
    private static final BcTeleplanAccessValidator.Scope CLINIC_WIDE =
            new BcTeleplanAccessValidator.Scope(true, java.util.Set.of(), java.util.Set.of());

    @BeforeEach
    void seedCommittedSource() {
        jdbc=new JdbcTemplate(dataSource);
        cacheManager.getCache(io.github.carlos_emr.carlos.config.CacheConfig.ACTIVE_PROVIDERS).clear();
        CarlosProperties properties=CarlosProperties.getInstance();
        previousHome=properties.getProperty("HOME_DIR"); previousCenter=properties.getProperty("dataCenterId");
        properties.setProperty("HOME_DIR",directory.toString()); properties.setProperty("dataCenterId","00001");
        jdbc.update("INSERT INTO provider (provider_no,first_name,last_name,ohip_no,billing_no,provider_type,status,comments,lastUpdateDate) "
                + "VALUES ('BC60','FAKE','Export','91234','81234','doctor','1','',NOW())");
        jdbc.update("INSERT INTO billing (billing_no,provider_no,provider_ohip_no,demographic_no,demographic_name,billingtype,status,billing_date,visitdate) "
                + "VALUES (?,'BC60','91234',985560,'FAKE,Export','MSP','O','2026-11-01','2026-11-01')",BILL);
        jdbc.update("INSERT INTO billingmaster (billingmaster_no,billing_no,billingstatus,service_date,bill_amount,billing_unit,payee_no,practitioner_no,datacenter,billing_code,correspondence_code) "
                + "VALUES (?,?,'O','20261101','12.34','1','81234','91234','00001','00100','0')",MASTER,BILL);
    }

    @AfterEach
    void removeCommittedSource() {
        if (jdbc != null) {
            jdbc.update("DELETE FROM billactivity WHERE creator='BC60'");
            jdbc.update("DELETE FROM wcb WHERE demographic_no=985560");
            jdbc.update("DELETE FROM billingservice WHERE description='FAKE-Wcb-6097'");
            jdbc.update("DELETE FROM billingmaster WHERE billingmaster_no IN (?,?)",MASTER,MASTER+10);
            jdbc.update("DELETE FROM billing WHERE billing_no IN (?,?)",BILL,BILL+10);
            jdbc.update("DELETE FROM provider WHERE provider_no IN ('BC60','BC61','BC62')");
            cacheManager.getCache(io.github.carlos_emr.carlos.config.CacheConfig.ACTIVE_PROVIDERS).clear();
        }
        var properties=CarlosProperties.getInstance();
        if(previousHome==null) properties.remove("HOME_DIR"); else properties.setProperty("HOME_DIR",previousHome);
        if(previousCenter==null) properties.remove("dataCenterId"); else properties.setProperty("dataCenterId",previousCenter);
    }

    private LegacyBcTeleplanExportService.Selection selection() {
        return new LegacyBcTeleplanExportService.Selection("91234,BC60","K","V03","");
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
            assertThat(batch.get("provideroHipNo")).isEqualTo("91234");
            assertThat(batch.get("teleplan_msp_practitioners")).isEqualTo("91234");
            assertThat(batch.get("teleplan_html_practitioners")).isEqualTo("91234");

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
                + "billing_unit,payee_no,practitioner_no,datacenter,billing_code,correspondence_code) "
                + "VALUES (?,?,'O','20261101','15.00','1','81234','91235','00001','00100','0')", MASTER + 10, BILL);

        assertThat(service.generate(selection(), "BC60", CLINIC_WIDE)).isEqualTo(1);

        var dao = SpringUtils.getBean(BillActivityDao.class);
        int id = jdbc.queryForObject("SELECT id FROM billactivity WHERE creator='BC60'", Integer.class);
        var batch = dao.find(id);
        assertThat(batch.getProviderOhipNo()).isEqualTo("91234");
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
                + "billing_unit,payee_no,practitioner_no,datacenter,billing_code,correspondence_code) "
                + "VALUES (?,?,'O','20261101','15.00','1','81234','91235','00001','00100','0')", MASTER + 10, BILL);
        int logsBefore = jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx", Integer.class);
        var headerOnly = new BcTeleplanAccessValidator.Scope(false, java.util.Set.of("BC60"), java.util.Set.of("91234"));

        assertThatThrownBy(() -> service.generate(selection(), "BC60", headerOnly))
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

        assertThatThrownBy(() -> service.generate(selection(), "BC60", null))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.billing)");

        assertThat(jdbc.queryForObject("SELECT status FROM billing WHERE billing_no=?", String.class, BILL)).isEqualTo("O");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billactivity WHERE creator='BC60'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx", Integer.class)).isEqualTo(logsBefore);
    }

    @Test
    void shouldCommitTheBatch_whenEveryContributingPractitionerIsInTheWriteScope() throws Exception {
        jdbc.update("INSERT INTO billingmaster (billingmaster_no,billing_no,billingstatus,service_date,bill_amount,"
                + "billing_unit,payee_no,practitioner_no,datacenter,billing_code,correspondence_code) "
                + "VALUES (?,?,'O','20261101','15.00','1','81234','91235','00001','00100','0')", MASTER + 10, BILL);
        var both = new BcTeleplanAccessValidator.Scope(false, java.util.Set.of("BC60"), java.util.Set.of("91234", "91235"));

        assertThat(service.generate(selection(), "BC60", both)).isEqualTo(1);

        assertThat(jdbc.queryForObject("SELECT status FROM billing WHERE billing_no=?", String.class, BILL)).isEqualTo("B");
        assertThat(jdbc.queryForList("SELECT billingstatus FROM billingmaster WHERE billing_no=? ORDER BY billingmaster_no",
                String.class, BILL)).containsExactly("B", "B");
    }

    @Test
    void shouldRecordTheClaimAndHtmlOwnersSeparately_whenTheInvoiceHeaderDiffers() throws Exception {
        jdbc.update("UPDATE billingmaster SET practitioner_no='91235' WHERE billingmaster_no=?", MASTER);

        assertThat(service.generate(selection(), "BC60", CLINIC_WIDE)).isEqualTo(1);

        int id = jdbc.queryForObject("SELECT id FROM billactivity WHERE creator='BC60'", Integer.class);
        var batch = SpringUtils.getBean(BillActivityDao.class).find(id);
        assertThat(batch.getTeleplanMspPractitioners()).containsExactly("91235");
        assertThat(batch.getTeleplanHtmlPractitioners()).containsExactly("91234", "91235");
    }

    @Test
    void shouldKeepTheFullClaimFileScope_whenAnotherProvidersActivityIsRetired() throws Exception {
        jdbc.update("INSERT INTO provider (provider_no,first_name,last_name,ohip_no,billing_no,provider_type,status,comments,lastUpdateDate) "
                + "VALUES ('BC61','FAKE','Second','91235','81234','doctor','1','',NOW())");
        jdbc.update("INSERT INTO billing (billing_no,provider_no,provider_ohip_no,demographic_no,demographic_name,billingtype,status,billing_date,visitdate) "
                + "VALUES (?,'BC61','91235',985561,'FAKE,Second','MSP','O','2026-11-01','2026-11-01')", BILL + 10);
        jdbc.update("INSERT INTO billingmaster (billingmaster_no,billing_no,billingstatus,service_date,bill_amount,billing_unit,payee_no,practitioner_no,datacenter,billing_code,correspondence_code) "
                + "VALUES (?,?,'O','20261101','12.34','1','81234','91235','00001','00100','0')", MASTER + 10, BILL + 10);
        assertThat(service.generate(new LegacyBcTeleplanExportService.Selection("all", "K", "V03", ""), "BC60", CLINIC_WIDE)).isEqualTo(2);
        var submittedFiles = jdbc.queryForList("SELECT DISTINCT ohipFilename FROM billactivity WHERE creator='BC60'", String.class);
        assertThat(submittedFiles).hasSize(1);
        String msp = submittedFiles.getFirst();
        assertThat(Files.readString(directory.resolve(msp))).contains(String.valueOf(MASTER), String.valueOf(MASTER + 10));
        jdbc.update("UPDATE billactivity SET status='D' WHERE creator='BC60' AND provideroHipNo='91235'");

        var dao = SpringUtils.getBean(BillActivityDao.class);
        var active = dao.findCurrentByFilename(msp);
        assertThat(active).singleElement().satisfies(batch -> {
            assertThat(batch.getTeleplanMspPractitioners()).containsExactly("91234", "91235");
            assertThat(batch.getTeleplanHtmlPractitioners()).containsExactly("91234");
        });
        var firstOnly = new BcTeleplanAccessValidator.Scope(false, java.util.Set.of(), java.util.Set.of("91234"));
        var both = new BcTeleplanAccessValidator.Scope(false, java.util.Set.of(), java.util.Set.of("91234", "91235"));
        assertThat(BcTeleplanAccessValidator.permitsDownload(msp, active, BcTeleplanAccessValidator.ReportType.MSP, firstOnly)).isFalse();
        assertThat(BcTeleplanAccessValidator.permitsDownload(msp, active, BcTeleplanAccessValidator.ReportType.MSP, both)).isTrue();
        assertThat(BcTeleplanAccessValidator.permitsDownload(active.getFirst().getHtmlFilename(), active,
                BcTeleplanAccessValidator.ReportType.HTML, firstOnly)).isTrue();
    }

    @Test
    void shouldCommitCompleteFilesLogsAndStatuses_onceOnRetry() throws Exception {
        int before=jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx",Integer.class);
        assertThat(service.generate(selection(), "BC60", CLINIC_WIDE)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM billing WHERE billing_no=?",String.class,BILL)).isEqualTo("B");
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("B");
        assertThat(jdbc.queryForObject("SELECT creator FROM billactivity WHERE providerohipno='91234' AND creator='BC60'",String.class)).isEqualTo("BC60");
        assertThat(directory.resolve("HK81234.001")).isRegularFile();
        String[] records = Files.readString(directory.resolve("HK81234.001")).split("\r\n", -1);
        assertThat(records).hasSize(3).endsWith("");
        assertThat(records[0]).hasSize(200).startsWith("VS100001").contains("V6242OSCAR_MCMASTER");
        assertThat(records[1]).hasSize(424).startsWith("C0200001");
        assertThat(records[1].substring(139, 146)).isEqualTo(String.valueOf(MASTER));
        assertThat(directory.resolve("HK91234_001.htm")).isRegularFile();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx",Integer.class)).isGreaterThan(before);
        assertThat(service.generate(selection(), "BC60", CLINIC_WIDE)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billactivity WHERE providerohipno='91234' AND creator='BC60'",Integer.class)).isEqualTo(1);
    }

    @Test
    void shouldKeepTheNewerClaimBilled_whenARefusalTargetsTheFirstLegacyExport() throws Exception {
        jdbc.update("UPDATE billingmaster SET paymentMethod=1 WHERE billingmaster_no=?", MASTER);
        assertThat(service.generate(selection(), "BC60", CLINIC_WIDE)).isOne();
        jdbc.update("UPDATE billing SET status='O' WHERE billing_no=?", BILL);
        jdbc.update("UPDATE billingmaster SET billingstatus='O' WHERE billingmaster_no=?", MASTER);
        assertThat(service.generate(selection(), "BC60", CLINIC_WIDE)).isOne();

        String first = Files.readAllLines(directory.resolve("HK81234.001")).get(1);
        String second = Files.readAllLines(directory.resolve("HK81234.002")).get(1);
        assertThat(first.substring(8, 15)).isNotEqualTo(second.substring(8, 15));
        for (String record : java.util.List.of(first, second)) {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx"
                    + " WHERE billingmaster_no=? AND sequence_no=? AND claim=?", Integer.class,
                    MASTER, Integer.parseInt(record.substring(8, 15)), record)).isOne();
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
                + "billing_unit,payee_no,practitioner_no,datacenter,billing_code,correspondence_code) "
                + "VALUES (?,?,'O','20261101','1.23','0','81234','91234','00001','00100','0')", MASTER + 10, BILL);
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx", Integer.class);

        assertThatThrownBy(() -> service.generate(selection(), "BC60", CLINIC_WIDE))
                .isInstanceOf(IllegalStateException.class)
                .hasRootCauseInstanceOf(IllegalArgumentException.class)
                .satisfies(failure -> assertThat(TeleplanExportErrors.describe(failure))
                        .isEqualTo(new TeleplanExportErrors.Failure(400, "Teleplan billing units must be between 1 and 999")));

        assertThat(jdbc.queryForObject("SELECT status FROM billing WHERE billing_no=?", String.class, BILL)).isEqualTo("O");
        assertThat(jdbc.queryForList("SELECT billingstatus FROM billingmaster WHERE billing_no=?", String.class, BILL))
                .containsExactly("O", "O");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billactivity WHERE creator='BC60'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx", Integer.class)).isEqualTo(before);
        assertThat(directory.resolve("HK81234.001")).doesNotExist();
    }

    @Test
    void shouldRollbackLogsAndStatuses_whenAllBatchNamesAreOccupied() throws Exception {
        int before=jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx",Integer.class);
        for (int batch=1; batch<=999; batch++) {
            Files.writeString(directory.resolve(String.format(java.util.Locale.ROOT,"HK81234.%03d",batch)),"owned collision fixture");
        }
        assertThatThrownBy(() -> service.generate(selection(), "BC60", CLINIC_WIDE)).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT status FROM billing WHERE billing_no=?",String.class,BILL)).isEqualTo("O");
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("O");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billactivity WHERE creator='BC60'",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM log_teleplantx",Integer.class)).isEqualTo(before);
        assertThat(directory.resolve("HK81234.001")).hasContent("owned collision fixture");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"claim","html","both"})
    void shouldSkipPriorYearArtifacts_withoutOverwritingOrRequiringCurrentYearActivity(String occupied) throws Exception {
        if (!"html".equals(occupied)) Files.writeString(directory.resolve("HK81234.001"),"prior-year claim");
        if (!"claim".equals(occupied)) Files.writeString(directory.resolve("HK91234_001.htm"),"prior-year report");
        assertThat(service.generate(selection(), "BC60", CLINIC_WIDE)).isEqualTo(1);
        assertThat(directory.resolve("HK81234.002")).isRegularFile();
        assertThat(directory.resolve("HK91234_002.htm")).isRegularFile();
        if (!"html".equals(occupied)) assertThat(directory.resolve("HK81234.001")).hasContent("prior-year claim");
        if (!"claim".equals(occupied)) assertThat(directory.resolve("HK91234_001.htm")).hasContent("prior-year report");
        assertThat(jdbc.queryForObject("SELECT batchcount FROM billactivity WHERE creator='BC60'",Integer.class)).isEqualTo(2);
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
    @Test
    void shouldSeparateBillingGroups_whenAllProvidersAreGenerated() throws Exception {
        jdbc.update("INSERT INTO provider (provider_no,first_name,last_name,ohip_no,billing_no,provider_type,status,comments,lastUpdateDate) "
                + "VALUES ('BC61','FAKE','Second','91235','81235','doctor','1','',NOW()),('BC62','FAKE','Unrelated','bad','bad','doctor','1','',NOW())");
        jdbc.update("INSERT INTO billing (billing_no,provider_no,provider_ohip_no,demographic_no,demographic_name,billingtype,status,billing_date,visitdate) "
                + "VALUES (?,'BC61','91235',985561,'FAKE,Second','MSP','O','2026-11-01','2026-11-01')",BILL+10);
        jdbc.update("INSERT INTO billingmaster (billingmaster_no,billing_no,billingstatus,service_date,bill_amount,billing_unit,payee_no,practitioner_no,datacenter,billing_code,correspondence_code) "
                + "VALUES (?,?,'O','20261101','12.34','1','81235','91235','00001','00100','0')",MASTER+10,BILL+10);
        assertThat(service.generate(new LegacyBcTeleplanExportService.Selection("all","K","V03",""), "BC60", CLINIC_WIDE)).isEqualTo(2);
        assertThat(Files.readString(directory.resolve("HK81234.001"))).startsWith("VS1").contains(String.valueOf(MASTER)).doesNotContain(String.valueOf(MASTER+10));
        assertThat(Files.readString(directory.resolve("HK81235.001"))).startsWith("VS1").contains(String.valueOf(MASTER+10)).doesNotContain(String.valueOf(MASTER));
    }

    private void makeWcbSource() {
        jdbc.update("UPDATE billing SET billingtype='WCB',status='W' WHERE billing_no=?",BILL);
        jdbc.update("INSERT INTO billingservice (service_code,description,value,billingservice_date,region) VALUES ('19950','FAKE-Wcb-6097','12.34','2026-01-01','BC')");
        var request=new org.springframework.mock.web.MockHttpServletRequest("POST","/billing/CA/BC/formwcb");
        var response=new org.springframework.mock.web.MockHttpServletResponse();
        request.getSession().setAttribute("user","BC60"); request.setParameter("saveAndClose","true");
        var login=org.mockito.Mockito.mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        io.github.carlos_emr.carlos.utility.LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(),login);
        var previous=org.apache.struts2.ActionContext.getContext();
        org.apache.struts2.ActionContext.of().withServletRequest(request).withServletResponse(response).bind();
        try {
            var action=new io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.WCBAction22Action();
            var security=org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
            org.mockito.Mockito.when(security.hasPrivilege(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.eq("_billing"),
                    org.mockito.ArgumentMatchers.eq("w"),org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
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
            assertThat(org.junit.jupiter.api.Assertions.assertDoesNotThrow(action::execute)).isEqualTo("saveAndClose");
            wcbId=((Number)request.getAttribute("WCBFormId")).intValue();
        } finally {
            if(previous==null) org.apache.struts2.ActionContext.clear(); else previous.bind();
        }
        // BillingSaveBilling2Action stores the link on the claim, never on the clinical form.
        jdbc.update("UPDATE billingmaster SET billing_code='19950',billingstatus='W',wcb_id=? WHERE billingmaster_no=?",wcbId,MASTER);
        assertThat(jdbc.queryForObject("SELECT billing_no FROM wcb WHERE id=?",Integer.class,wcbId)).isZero();
        assertThat(jdbc.queryForObject("SELECT bill_amount FROM wcb WHERE id=?",String.class,wcbId)).isNull();
    }

    @Test
    void shouldUseTheActualClaimIdAndAmount_forWcbExport() throws Exception {
        makeWcbSource();
        assertThat(service.generate(selection(), "BC60", CLINIC_WIDE)).isEqualTo(1);
        assertThat(Files.readString(directory.resolve("HK81234.001"))).contains(String.valueOf(MASTER),"0001234");
        assertThat(jdbc.queryForObject("SELECT total FROM billactivity WHERE creator='BC60'",String.class)).isEqualTo("12.34");
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("B");
    }

    @Test
    void shouldReadTheSameProductionWcbLink_inBothExportEngines() throws Exception {
        makeWcbSource();
        // The modern engine hydrates primitive entity fields which the legacy scalar fixture omits.
        jdbc.update("UPDATE billing SET appointment_no=0,clinic_no=0 WHERE billing_no=?",BILL);
        jdbc.update("UPDATE billingmaster SET demographic_no=985560,appointment_no=0,paymentMethod=0,dx_code1='250' WHERE billingmaster_no=?",MASTER);
        jdbc.update("UPDATE wcb SET w_duration=0 WHERE id=?",wcbId);
        jdbc.update("UPDATE billingmaster SET bill_amount='12.3' WHERE billingmaster_no=?",MASTER);
        jdbc.update("UPDATE wcb SET bill_amount='12.3' WHERE id=?",wcbId);
        var submission=simulateModernBatch();
        assertThat(submission.getNumClaims()).isEqualTo(1);
        assertThat(submission.getMspFile()).contains(String.valueOf(MASTER),"0001230");
        assertThat(submission.getBigTotal()).isEqualByComparingTo("12.30");
        assertThat(service.generate(selection(), "BC60", CLINIC_WIDE)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT billing_no FROM wcb WHERE id=?",Integer.class,wcbId)).isZero();
    }

    private io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanSubmission simulateModernBatch() throws Exception {
        var writer=new io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanFileWriter();
        writer.setBillingmasterDAO(io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO.class));
        var patients=org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.DemographicManager.class);
        var patient=new io.github.carlos_emr.carlos.commn.model.Demographic();
        patient.setFirstName("FAKE"); patient.setLastName("Worker"); patient.setSex("M"); patient.setHin("1234567890");
        org.mockito.Mockito.when(patients.getDemographic(org.mockito.ArgumentMatchers.any(),org.mockito.ArgumentMatchers.anyString())).thenReturn(patient);
        writer.setDemographicManager(patients);
        var provider=org.mockito.Mockito.mock(io.github.carlos_emr.carlos.providers.data.ProviderData.class);
        org.mockito.Mockito.when(provider.getOhip_no()).thenReturn("91234");
        return writer.getSubmission(null,true,new io.github.carlos_emr.carlos.providers.data.ProviderData[]{provider},"00001");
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
        assertThatThrownBy(this::simulateModernBatch).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A WCB invoice must have one open form and one eligible claim");
        assertThat(jdbc.queryForObject("SELECT status FROM billing WHERE billing_no=?", String.class, BILL)).isEqualTo("W");
        assertThat(jdbc.queryForList(statuses, String.class, BILL)).isEqualTo(original);
    }

    @Test
    void shouldPublishNoClaim_whenAWcbInvoiceHasNoOpenLine() throws Exception {
        makeWcbSource();
        jdbc.update("UPDATE billing SET appointment_no=0,clinic_no=0 WHERE billing_no=?", BILL);
        jdbc.update("UPDATE billingmaster SET demographic_no=985560,appointment_no=0,paymentMethod=0,billingstatus='B' WHERE billingmaster_no=?", MASTER);
        var submission = simulateModernBatch();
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
        assertThatThrownBy(this::simulateModernBatch).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A WCB invoice must have one open form and one eligible claim");
        assertThat(jdbc.queryForObject("SELECT status FROM billing WHERE billing_no=?", String.class, BILL)).isEqualTo("W");
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?", String.class, MASTER)).isEqualTo("W");
    }

    @Test
    void shouldKeepWcbClaimsPending_whenTheFormAndClaimFeeCodesDisagree() {
        makeWcbSource(); jdbc.update("UPDATE wcb SET w_feeitem='19951' WHERE id=?",wcbId);
        assertThatThrownBy(() -> service.generate(selection(), "BC60", CLINIC_WIDE)).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("W");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billactivity WHERE creator='BC60'",Integer.class)).isZero();
        assertThat(directory.resolve("HK81234.001")).doesNotExist();
    }

    @Test
    void shouldRetainLegacyInvoiceLinkedForms_whenNoClaimSideLinkWasStored() throws Exception {
        makeWcbSource();
        jdbc.update("UPDATE wcb SET billing_no=?,status='O' WHERE id=?",BILL,wcbId);
        jdbc.update("UPDATE billingmaster SET wcb_id=NULL WHERE billingmaster_no=?",MASTER);
        assertThat(service.generate(selection(), "BC60", CLINIC_WIDE)).isEqualTo(1);
        assertThat(Files.readString(directory.resolve("HK81234.001"))).contains(String.valueOf(MASTER),"0001234");
    }

    @Test
    void shouldRefuseAmbiguousLegacyForms_withoutChoosingOneOrMarkingTheClaim() {
        makeWcbSource();
        jdbc.update("UPDATE wcb SET billing_no=?,status='O' WHERE id=?",BILL,wcbId);
        jdbc.update("UPDATE billingmaster SET wcb_id=0 WHERE billingmaster_no=?",MASTER);
        jdbc.update("INSERT INTO wcb (billing_no,demographic_no,provider_no,bill_amount,w_feeitem,status,formCreated,formEdited) "
                + "VALUES (?,985560,'0',NULL,'19950','O',NOW(),NOW())",BILL);
        assertThatThrownBy(() -> service.generate(selection(), "BC60", CLINIC_WIDE)).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("W");
        assertThat(directory.resolve("HK81234.001")).doesNotExist();
    }

    @Test
    void shouldRefuseBrokenExplicitLinks_withoutFallingBackToAnUnrelatedLegacyForm() {
        makeWcbSource();
        jdbc.update("UPDATE wcb SET billing_no=?,status='O' WHERE id=?",BILL,wcbId);
        jdbc.update("UPDATE billingmaster SET wcb_id=2147483647 WHERE billingmaster_no=?",MASTER);
        assertThatThrownBy(() -> service.generate(selection(), "BC60", CLINIC_WIDE)).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("W");
        assertThat(directory.resolve("HK81234.001")).doesNotExist();
    }

    @Test
    void shouldNotTreatAnOlderFilenameAsCommitEvidence_whenNewExportRollsBack() {
        jdbc.update("INSERT INTO billactivity (monthCode,batchcount,groupno,providerohipno,ohipfilename,htmlfilename,creator,updatedatetime,status) "
                + "VALUES ('K',1,'81234','91234','HK81234.001','HK91234_001.htm','BC60',DATE_SUB(NOW(),INTERVAL 1 YEAR),'D')");
        jdbc.execute("CREATE TRIGGER FAKE_6097_export_failure BEFORE UPDATE ON billingmaster FOR EACH ROW "
                + "BEGIN IF NEW.billingmaster_no=" + MASTER + " AND NEW.billingstatus='B' THEN "
                + "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='synthetic export rollback'; END IF; END");
        try {
            assertThatThrownBy(() -> service.generate(selection(), "BC60", CLINIC_WIDE)).isInstanceOf(IllegalStateException.class);
            assertThat(jdbc.queryForObject("SELECT status FROM billing WHERE billing_no=?",String.class,BILL)).isEqualTo("O");
            assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("O");
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billactivity WHERE creator='BC60'",Integer.class)).isEqualTo(1);
            assertThat(directory.resolve("HK81234.001")).doesNotExist();
            assertThat(directory.resolve("HK91234_001.htm")).doesNotExist();
        } finally { jdbc.execute("DROP TRIGGER FAKE_6097_export_failure"); }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings={"bad", "12.345", "100000.00", "-1.00", "1e3"})
    void shouldRefuseUnrepresentableAmounts_withoutPublishingOrMarkingBilled(String amount) {
        jdbc.update("UPDATE billingmaster SET bill_amount=? WHERE billingmaster_no=?", amount, MASTER);
        assertThatThrownBy(() -> service.generate(selection(), "BC60", CLINIC_WIDE)).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("O");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billactivity WHERE creator='BC60'",Integer.class)).isZero();
        assertThat(directory.resolve("HK81234.001")).doesNotExist();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans={false,true})
    void shouldEncodeDecimalDollarsAsExactCents_andKeepTheActivityTotalConsistent(boolean wcb) throws Exception {
        if (wcb) {
            makeWcbSource();
            jdbc.update("UPDATE wcb SET bill_amount='12.3' WHERE id=?",wcbId);
        }
        jdbc.update("UPDATE billingmaster SET bill_amount='12.3' WHERE billingmaster_no=?",MASTER);
        assertThat(service.generate(selection(), "BC60", CLINIC_WIDE)).isEqualTo(1);
        assertThat(Files.readString(directory.resolve("HK81234.001"))).contains("0001230");
        assertThat(jdbc.queryForObject("SELECT total FROM billactivity WHERE creator='BC60'",String.class)).isEqualTo("12.30");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"bad", "12.345", "100000.00"})
    void shouldListInvalidClaimsAndKeepSimulating_withoutMutatingBilling(String amount) {
        jdbc.update("UPDATE billingmaster SET bill_amount=? WHERE billingmaster_no=?",amount,MASTER);
        var extract = new io.github.carlos_emr.carlos.billings.ca.bc.MSP.ExtractBean();
        extract.seteFlag("0"); extract.setProviderNo("91234");
        extract.dbQuery();
        assertThat(extract.getHtmlCode()).contains("Claim cannot be exported",String.valueOf(MASTER));
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("O");
        assertThat(extract.getMasterIdsToMark()).isEmpty();
    }

    @Test
    void shouldListWcbLinkProblemsInSimulation_withoutAbortingThePreview() {
        makeWcbSource();
        jdbc.update("UPDATE billingmaster SET wcb_id=0 WHERE billingmaster_no=?",MASTER);
        var extract = new io.github.carlos_emr.carlos.billings.ca.bc.MSP.ExtractBean();
        extract.seteFlag("0"); extract.setProviderNo("91234");
        extract.dbQuery();
        assertThat(extract.getHtmlCode()).contains("WCB invoice " + BILL,"cannot be exported");
        assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",String.class,MASTER)).isEqualTo("W");
    }

    @Test
    void shouldExportAnAdditionalWcbFee_fromTheClaimWithoutDuplicatingFormNotes() throws Exception {
        makeWcbSource();
        jdbc.update("UPDATE wcb SET w_extrafeeitem='19951',formNeeded=1 WHERE id=?",wcbId);
        jdbc.update("UPDATE billingmaster SET billing_code='19951',bill_amount='7.25' WHERE billingmaster_no=?",MASTER);
        assertThat(service.generate(selection(), "BC60", CLINIC_WIDE)).isEqualTo(1);
        String file=Files.readString(directory.resolve("HK81234.001"));
        assertThat(file).contains("19951","0000725").doesNotContain("N01");
        assertThat(jdbc.queryForObject("SELECT total FROM billactivity WHERE creator='BC60'",String.class)).isEqualTo("7.25");
    }

}
