/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS00Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS21Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS22Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS23Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS25Dao;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.AccountReportComposer;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.AccountReportForm;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.RemittanceImportController;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanRemittanceImportService;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanFileWriter;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanReportFileService;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanSequenceDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanC12;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.entities.MSPBill;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.transaction.TestTransaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;


/** Native date/decimal/report behavior against a fresh physical BC Flyway schema. */
@Tag("integration")
@Tag("dao")
@Tag("mariadb-native")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_SCHEMA", matches = "flyway")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_PROVINCE", matches = "bc")
class BcBillingNativeMariaDbIntegrationTest extends CarlosTestBase {
    @Autowired @Qualifier("billingmasterDAO") private BillingmasterDAO dao;
    @Autowired @Qualifier("billingDaoImpl") private BillingDao billingDao;
    @Autowired private TeleplanC12Dao refusals;
    @Autowired private TeleplanS21Dao summaries;
    @Autowired private PlatformTransactionManager transactions;
    @TempDir private Path documents;
    @Autowired private BillingServiceDao billingServiceDao;
    @Autowired private DataSource dataSource;
    @Autowired private io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao historyDao;
    @Autowired private io.github.carlos_emr.carlos.billing.CA.dao.WcbBpCodeDao bodyParts;
    @jakarta.persistence.PersistenceContext(unitName = "entityManagerFactory")
    private jakarta.persistence.EntityManager entityManager;
    private JdbcTemplate jdbc;
    private static final int BILL = 9554601;
    private static final int MASTER = 9554601;

    @BeforeEach
    void seedOwnedBcRows() {
        jdbc = new JdbcTemplate(dataSource);
        jdbc.update("insert into provider (provider_no, first_name, last_name, ohip_no, billing_no, provider_type, status, lastUpdateDate) values (?, ?, ?, ?, ?, 'doctor', '1', now())",
                "BC54", "FAKE", "Provider5546", "91234", "81234");
        jdbc.update("insert into provider (provider_no, first_name, last_name, ohip_no, billing_no, provider_type, status, lastUpdateDate) values (?, ?, ?, ?, ?, 'doctor', '1', now())",
                "BC55", "FAKE", "Payee5546", "81234", "81234");
        jdbc.update("insert into demographic (demographic_no, first_name, last_name) values (?, ?, ?)",
                985546, "BC", "FAKE-5546");
        jdbc.update("insert into billing (billing_no, provider_no, apptProvider_no, provider_ohip_no, demographic_no, demographic_name, billingtype, status, billing_date, visitdate) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                BILL, "BC54", "BC54", "91234", 985546, "FAKE-5546,BC", "MSP", "O", "2026-10-15", "2026-10-15");
        master(MASTER, "O", "20261015", "10.00");
    }

    private void master(int id, String status, String date, String amount) {
        jdbc.update("insert into billingmaster (billingmaster_no, billing_no, billingstatus, service_date, bill_amount, payee_no, practitioner_no, datacenter) values (?, ?, ?, ?, ?, ?, ?, ?)",
                id, BILL, status, date, amount, "81234", "91234", "00001");
    }

    @Test
    void shouldMatchPackagedSqlSettings_forApplicationConnections() {
        assertThat(jdbc.queryForObject("select @@SESSION.innodb_strict_mode", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select @@SESSION.sql_mode", String.class)).isEmpty();
    }

    @Test
    void shouldRetainNumericTimeRules_fromPhysicalTinyintFlags() {
        jdbc.update("insert into billing_msp_servicecode_times (billingservice_no, timeRange) values (?, ?)",
                "5694START", 0);
        jdbc.update("insert into billing_msp_servicecode_times (billingservice_no, timeRange) values (?, ?)",
                "5694RANGE", 1);

        assertThat(billingServiceDao.findTimeRules()).contains(
                new BillingServiceDao.TimeRule("5694START", "0"),
                new BillingServiceDao.TimeRule("5694RANGE", "1"));
    }

    @Test
    void shouldPreserveCharacterStatusAndCallerWrites_whenReadingCurrentBillState() {
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo("O");
        var state = dao.findCurrentBillState(String.valueOf(MASTER));
        assertThat(state.practitionerNo()).isEqualTo("BC54");
        assertThat(state.billingType()).isEqualTo("MSP");
        assertThat(state.status()).isEqualTo("O");
        assertThat(state.amount()).isEqualTo("10.00");
        jdbc.update("UPDATE billingmaster SET billingstatus='P' WHERE billingmaster_no=?", MASTER);
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo("P");
        assertThat(dao.findCurrentBillState(String.valueOf(MASTER)).status()).isEqualTo("P");
        assertThat(dao.findBillStatus(String.valueOf(MASTER + 1))).isNull();
        assertThat(dao.findCurrentBillState(String.valueOf(MASTER + 1))).isNull();
    }

    @Test
    void shouldPreserveProviderStatusDateAndServiceOrder_forInvoiceReads() {
        master(MASTER + 1, "O", "20261001", "12.30");
        master(MASTER + 2, "D", "20261010", "5.00");
        assertThat(dao.findBcBills("BC54", "812%", "BC54", "2026-10-01", "2026-10-15",
                false, false, false, false, MSPReconcile.REP_INVOICE))
                .extracting(BcBillingRows.BillRow::billingmasterNo)
                .containsExactly(String.valueOf(MASTER + 1), String.valueOf(MASTER));
        assertThat(dao.findBcBills("BC54", "81234", "other", "", "",
                false, false, false, false, MSPReconcile.REP_INVOICE)).isEmpty();
        assertThat(dao.findBcBills("BC54", "81234", "BC54", "20261015", "20261015",
                false, false, false, false, MSPReconcile.REP_INVOICE))
                .extracting(BcBillingRows.BillRow::billAmount).containsExactly("10.00");
        assertThat(dao.findBcBills("BC54", "81234", "BC54", "", "",
                false, true, false, false, MSPReconcile.REP_INVOICE)).isEmpty();
    }

    @Test
    void shouldExcludeInvalidStoredDates_onlyWhenFilteringServiceOrPaymentDates() {
        master(MASTER + 1, "O", "20260230", "20.00");
        master(MASTER + 2, "O", "20260900", "30.00");
        remittance("0000100", "20261015");
        remittance("0000200", "20260230");
        remittance("0000300", "20260900");

        assertThat(billingDao.findByManyThings("O", "BC54", null, null, null, false, false, false, false))
                .hasSize(3);
        assertThat(dao.findBcPayments("BC54", "81234", "BC54", "", "", false, false, false, false))
                .hasSize(3);
        for (String[] bounds : java.util.List.of(new String[]{"2026-01-01", "20261231"},
                new String[]{"20260101", ""}, new String[]{"", "2026-12-31"})) {
            String start = bounds[0];
            String end = bounds[1];
            assertThat(billingDao.findByManyThings("O", "BC54", start, end, null, false, false, false, false))
                    .extracting(row -> ((Number) row[19]).intValue()).containsExactly(MASTER);
            assertThat(dao.findBcBills("BC54", "81234", "BC54", start, end,
                    false, false, false, false, MSPReconcile.REP_INVOICE))
                    .extracting(BcBillingRows.BillRow::billingmasterNo).containsExactly(String.valueOf(MASTER));
            assertThat(dao.findBcPayments("BC54", "81234", "BC54", start, end, false, false, false, false))
                    .extracting(BcBillingRows.PaymentRow::tPayment).containsExactly("20261015");
        }
    }

    /** Adjust Bill once stored the date as it was typed, and those forms sort outside the compact dates. */
    @Test
    void shouldFindTheBillOfThePeriod_whenItsServiceDateWasStoredAsTyped() {
        int id = MASTER;
        for (String typed : java.util.List.of("2026/1/5", "2026-1-5", "2026.1.5", "26/1/5", "26-01-05", "260105")) {
            master(++id, "O", typed, "10.00");
        }
        String[] january = java.util.stream.IntStream.rangeClosed(MASTER + 1, id).mapToObj(String::valueOf).toArray(String[]::new);
        for (String outside : java.util.List.of("2026/2/8", "260228", "2025/9/3", "251231", "1/5/2026")) {
            master(++id, "O", outside, "20.00");
        }

        assertThat(billingDao.findByManyThings("O", "BC54", "2026-01-05", "2026-01-31", null, false, false, false, false))
                .extracting(row -> String.valueOf(row[19])).containsExactlyInAnyOrder(january);
        for (String report : java.util.List.of(MSPReconcile.REP_INVOICE, MSPReconcile.REP_ACCOUNT_REC)) {
            var bills = dao.findBcBills("BC54", "81234", "BC54", "20260105", "20260131",
                    false, false, false, false, report);
            assertThat(bills).extracting(BcBillingRows.BillRow::billingmasterNo).containsExactlyInAnyOrder(january);
            assertThat(bills).extracting(BcBillingRows.BillRow::serviceDate).containsOnly("20260105");
        }
        assertThat(dao.findBcBills("BC54", "81234", "BC54", "20260101", "", false, false, false, false,
                MSPReconcile.REP_INVOICE)).hasSize(january.length + 3);
        assertThat(dao.findBcBills("BC54", "81234", "BC54", "", "20251231", false, false, false, false,
                MSPReconcile.REP_INVOICE)).hasSize(2);
    }

    /** The column kept 2026/01/ of a typed 2026/01/15 and 2026/1/1 of 2026/1/15. The invoice has the whole date. */
    @Test
    void shouldTakeTheDayFromTheInvoice_whenTheColumnCutTheTypedDate() {
        jdbc.update("update billing set billing_date='2026-01-15' where billing_no=?", BILL);
        master(MASTER + 1, "O", "2026/01/15", "10.00");
        master(MASTER + 2, "O", "2026/1/15", "10.00");
        assertThat(jdbc.queryForList("select service_date from billingmaster where billing_no=? order by billingmaster_no",
                String.class, BILL)).containsExactly("20261015", "2026/01/", "2026/1/1");
        String[] cut = {String.valueOf(MASTER + 1), String.valueOf(MASTER + 2)};

        for (String[] period : new String[][]{{"2026-01-15", "2026-01-15"}, {"20260101", "20260131"}, {"", "20260115"}}) {
            assertThat(billingDao.findByManyThings("O", "BC54", period[0], period[1], null, false, false, false, false))
                    .extracting(row -> String.valueOf(row[19])).containsExactlyInAnyOrder(cut);
            for (String report : java.util.List.of(MSPReconcile.REP_INVOICE, MSPReconcile.REP_ACCOUNT_REC)) {
                var bills = dao.findBcBills("BC54", "81234", "BC54", period[0], period[1],
                        false, false, false, false, report);
                assertThat(bills).extracting(BcBillingRows.BillRow::billingmasterNo).containsExactlyInAnyOrder(cut);
                assertThat(bills).extracting(BcBillingRows.BillRow::serviceDate).containsOnly("20260115");
            }
        }
        assertThat(billingDao.findByManyThings("O", "BC54", "20260101", "20260114", null, false, false, false, false)).isEmpty();
        assertThat(billingDao.findByManyThings("O", "BC54", "20260116", "20260930", null, false, false, false, false)).isEmpty();
    }

    /** The payment reports select by payment date and print the service date beside it. */
    @Test
    void shouldGiveThePaymentReportsTheDay_whenTheServiceDateWasStoredAsTyped() {
        jdbc.update("update billing set billing_date='2026-01-05' where billing_no=?", BILL);
        jdbc.update("insert into billing_history (billingmaster_no, creation_date, amount_received, payment_type_id) values (?, ?, ?, ?)",
                MASTER, "2026-02-10 12:00:00", "12.30", 1);
        remittance("001001", "20260210");
        for (String[] stored : new String[][]{{"2026/1/5", "20260105"}, {"260105", "20260105"}, {"2026/01/", "20260105"},
                {"1/5/2026", "1/5/2026"}, {"00000000", "00000000"}, {"", ""}}) {
            jdbc.update("update billingmaster set service_date=? where billingmaster_no=?", stored[0], MASTER);
            jdbc.update("update billing set billingtype='MSP' where billing_no=?", BILL);
            assertThat(dao.findBcPayments("BC54", "81234", "BC54", "20260201", "20260228", false, false, false, false))
                    .extracting(BcBillingRows.PaymentRow::serviceDate).containsExactly(stored[1]);
            assertThat(dao.findBcRemittance("81234", "95546"))
                    .extracting(BcBillingRows.RemittanceRow::t_servicedate).containsExactly(stored[1]);
            jdbc.update("update billing set billingtype='Pri' where billing_no=?", BILL);
            assertThat(dao.findBcPrivatePayments("BC54", "81234", "BC54", "20260201", "20260228"))
                    .extracting(BcBillingRows.PrivatePaymentRow::serviceDate).containsExactly(stored[1]);
        }
    }

    @Test
    void shouldKeepTheStoredServiceDate_whenTheInvoiceHasNoDate() {
        for (String invoiceDate : new String[]{null, "0000-00-00"}) {
            jdbc.update("update billing set billing_date=? where billing_no=?", invoiceDate, BILL);
            for (String[] stored : new String[][]{{"20261015", "20261015"}, {"2026/1/5", "20260105"}, {"2026/01/", "2026/01/"}}) {
                jdbc.update("update billingmaster set service_date=? where billingmaster_no=?", stored[0], MASTER);
                assertThat(dao.findBcBills("BC54", "81234", "BC54", "", "", false, false, false, false, MSPReconcile.REP_INVOICE))
                        .extracting(BcBillingRows.BillRow::serviceDate).containsExactly(stored[1]);
            }
        }
    }

    /** The whole way from the column to the page, for a bill beside one whose text names no day. */
    @Test
    void shouldDownloadEveryPdf_whenServiceDatesWereStoredAsTyped() throws Exception {
        String day = new java.text.SimpleDateFormat("dd-MMM-yy").format(java.sql.Date.valueOf("2026-01-05"));
        jdbc.update("update billing set billing_date='2026-01-05' where billing_no=?", BILL);
        master(MASTER + 1, "O", "1/5/2026", "20.00");
        remittance("001001", "20260210");
        jdbc.update("update teleplanS00 set t_exp1='AA', t_exp2='' where s21_id=95546");
        for (String stored : java.util.List.of("2026/1/5", "260105", "2026/01/")) {
            jdbc.update("update billingmaster set service_date=? where billingmaster_no=?", stored, MASTER);
            for (String[] report : new String[][]{{MSPReconcile.REP_INVOICE, "O"}, {MSPReconcile.REP_ACCOUNT_REC, "O"},
                    {MSPReconcile.REP_REJ, MSPReconcile.REJECTED}, {MSPReconcile.REP_WO, MSPReconcile.BADDEBT},
                    {MSPReconcile.REP_PAYREF, "O"}, {MSPReconcile.REP_MSPREM, "O"}}) {
                jdbc.update("update billingmaster set billingstatus=? where billing_no=?", report[1], BILL);
                assertThat(accountingPdf(report[0])).as("%s, %s", report[0], stored)
                        .contains("FAKE-5546,BC", day).doesNotContain("null");
            }
        }
        var receivable = new MSPReconcile(true).getBillsByType("BC54", "81234", "BC54", "20260101", "20260131",
                false, false, false, false, MSPReconcile.REP_ACCOUNT_REC);
        assertThat(receivable.list).extracting(bill -> ((MSPBill) bill).getServiceDateRange()).containsExactly("4");
    }

    /** The text of a PDF as the Accounting Reports page downloads it without dates, without its white space. */
    private String accountingPdf(String report) throws Exception {
        var written = new java.io.ByteArrayOutputStream();
        new AccountReportComposer().writePdf(new AccountReportForm("pdf", report, "ALL", "81234", "ALL", "", "",
                true, true, true, true, "95546"), written);
        try (var pdf = org.apache.pdfbox.Loader.loadPDF(written.toByteArray())) {
            return new org.apache.pdfbox.text.PDFTextStripper().getText(pdf).replaceAll("\\s+", "");
        }
    }

    @Test
    void shouldPreservePrivatePaymentSignsAndDateBounds_withoutInternalAdjustments() {
        jdbc.update("update billing set billingtype='Pri' where billing_no=?", BILL);
        jdbc.update("insert into billing_history (billingmaster_no, creation_date, amount_received, payment_type_id) values (?, ?, ?, ?)",
                MASTER, "2026-10-15 23:59:59", "-12.34", 1);
        jdbc.update("insert into billing_history (billingmaster_no, creation_date, amount_received, payment_type_id) values (?, ?, ?, ?)",
                MASTER, "2026-10-15 12:00:00", "12.30", 10);
        var rows = dao.findBcPrivatePayments("BC54", "81234", "BC54", "20261015", "20261015");
        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.amountReceived()).isEqualTo("-12.34");
            assertThat(row.creationDate().toString()).isEqualTo("2026-10-15");
        });
        var report = new MSPReconcile(true).getPrivatePayments("BC54", "81234", "BC54", "2026-10-15", "2026-10-15");
        assertThat(report.list).singleElement().satisfies(value -> {
            MSPBill bill = (MSPBill) value;
            assertThat(bill.amount).isEqualTo("-12.34");
            assertThat(bill.paymentDate).isEqualTo("20261015");
            assertThat(bill.type).isEqualTo("RFD");
        });
        jdbc.update("update billingmaster set billingstatus='D' where billingmaster_no=?", MASTER);
        assertThat(dao.findBcPrivatePayments("BC54", "81234", "BC54", "", "")).isEmpty();
    }

    /** The packaged server cuts an overlong value without an error, so the column has to hold the sign as well. */
    @Test
    void shouldKeepEveryCharacter_ofALargeDebit() {
        var history = new BillingHistoryDAO();
        history.createBillingHistoryArchive(String.valueOf(MASTER), -1234.56, MSPReconcile.PAYTYPE_IA);
        history.createBillingHistoryArchive(String.valueOf(MASTER), -99999.99, MSPReconcile.PAYTYPE_IA);
        entityManager.flush();
        assertThat(jdbc.queryForList("SELECT amount_received FROM billing_history WHERE billingmaster_no=? ORDER BY id",
                String.class, MASTER)).containsExactly("-1234.56", "-99999.99");
    }

    private void remittance(String paid, String paymentDate) {
        jdbc.update("insert into teleplanS00 (s21_id, t_officeno, t_practitionerno, t_payeeno, t_payment, t_paidamt, t_dataseq) values (?, ?, ?, ?, ?, ?, ?)",
                95546, String.valueOf(MASTER), "91234", "81234", paymentDate, paid, "0000042");
    }

    private static String summary(String payee) {
        return "S21T99990000001202610161" + payee + "999999" + " ".repeat(25) + "0".repeat(45) + " ".repeat(61);
    }

    private void upload(String... records) throws Exception {
        assertThat(processFile("test-refusals.txt", records).getStatus()).isEqualTo(200);
    }

    private MockHttpServletResponse processFile(String filename, String... records) throws Exception {
        return processFile(filename, summaries, records);
    }

    /** The service as the application has it, with its transaction. */
    private TeleplanRemittanceImportService importer(TeleplanS21Dao headers) {
        var beans = applicationContext.getAutowireCapableBeanFactory();
        var service = new TeleplanRemittanceImportService(headers, beans.getBean(TeleplanS00Dao.class),
                beans.getBean(TeleplanS22Dao.class), beans.getBean(TeleplanS23Dao.class), beans.getBean(TeleplanS25Dao.class),
                beans.getBean(TeleplanC12Dao.class), dao);
        return (TeleplanRemittanceImportService) beans.applyBeanPostProcessorsAfterInitialization(service, "remittances");
    }

    private MockHttpServletResponse processFile(String filename, TeleplanS21Dao headers, String... records) throws Exception {
        var response = new MockHttpServletResponse();
        Files.writeString(documents.resolve(filename), String.join("\r\n", records) + "\r\n");
        var request = new MockHttpServletRequest("POST", "/billing/CA/BC/ProcessRemittance");
        request.setAttribute("filename", filename);
        var properties = CarlosProperties.getInstance();
        Object previous = properties.setProperty("DOCUMENT_DIR", documents.toString());
        try {
            new RemittanceImportController(new TeleplanReportFileService(), importer(headers),
                    org.mockito.Mockito.mock(io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModelAssembler.class),
                    org.mockito.Mockito.mock(io.github.carlos_emr.carlos.billings.ca.bc.adjust.BillStatusViewModelAssembler.class))
                    .importFetched(request, response);
            return response;
        } finally {
            if (previous == null) properties.remove("DOCUMENT_DIR");
            else properties.put("DOCUMENT_DIR", previous);
        }
    }

    @Test
    void shouldKeepMovedPaymentsOutOfLocalBalancesAndReports_whenFoliosCoincide() throws Exception {
        String folio = String.valueOf(MASTER);
        String moved = "S00A1234000000220261016P8123412345691234"
                + "20260422ABTEST" + " ".repeat(14) + "9012372173002026042100"
                + "00201001000023467" + "0010200101" + "0012345" + folio
                + "HS" + " ".repeat(12 + 63 + 10) + "O00000000" + " ".repeat(2 + 8 + 31);
        upload(summary("81234"), moved);
        String header = jdbc.queryForObject("SELECT s21_id FROM teleplanS00 WHERE t_officeno=? AND t_s00type='S00'",
                String.class, folio);
        var reconcile = new MSPReconcile(true);
        assertThat(reconcile.getAmountPaid(folio, "MSP")).isZero();
        assertThat(reconcile.getAmountOwing(folio, "10.00", "MSP")).isEqualTo(10.0);
        assertThat(reconcile.getS00Map()).doesNotContainKey(folio);
        assertThat(dao.findBillStatus(folio)).isEqualTo("O");
        assertThat(dao.findBcPayments("BC54", "81234", "BC54", "", "", false, false, true, false)).isEmpty();
        assertThat(dao.findBcRemittance("81234", header)).isEmpty();

        remittance("0000321", "20261016");
        jdbc.update("UPDATE teleplanS00 SET t_s00type='S02' WHERE s21_id=95546 AND t_paidamt='0000321'");
        assertThat(reconcile.getAmountPaid(folio, "MSP")).isEqualTo(3.21);
        assertThat(reconcile.getAmountOwing(folio, "10.00", "MSP")).isEqualTo(6.79);
        assertThat(reconcile.getS00Map()).containsEntry(folio, "0000042");
        assertThat(dao.findBcPayments("BC54", "81234", "BC54", "", "", false, false, true, false)).hasSize(1);
        assertThat(dao.findBcRemittance("81234", "95546")).hasSize(1);
    }

    private static TeleplanC12 refusal(int master, String sequence) {
        var row = new TeleplanC12();
        row.setS21Id(95546);
        row.setFileName("test-refusals.txt");
        row.setDataCentre("T9999");
        row.setDataSeq(sequence);
        row.setPayeeNo("81234");
        row.setPractitionerNo("91234");
        row.setExp1("HA");
        row.setExp2("DR");
        row.setExp3("FX");
        row.setExp4("AB");
        row.setExp5("CD");
        row.setExp6("XY");
        row.setExp7("ZZ");
        row.setFiller(" ".repeat(24));
        row.setOfficeFolioClaimNo(String.valueOf(master));
        return row;
    }

    @Test
    void shouldCommitTheRefusalAndHistoryOnce_whenReplayedAfterAStatusChange() throws Exception {
        jdbc.update("UPDATE billingmaster SET paymentMethod='1' WHERE billingmaster_no=?", MASTER);
        upload(summary("54321"));
        String refusalLine = "C12T999900000058123491234HADRFXABCDXYZZ" + MASTER + " ".repeat(24);
        String[] mixed = {summary("81234"), summary("54321"), refusalLine};
        upload(mixed);
        assertThat(jdbc.queryForList("SELECT s.t_payeeno FROM teleplanC12 c JOIN teleplanS21 s ON s.s21_id=c.s21_id"
                + " WHERE c.t_officefolioclaimno=?", String.class, String.valueOf(MASTER))).containsExactly("81234");
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo(MSPReconcile.REJECTED);
        jdbc.update("UPDATE billingmaster SET billingstatus='O' WHERE billingmaster_no=?", MASTER);
        entityManager.clear();
        upload(mixed);
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo("O");
        assertThat(refusals.findByOfficeClaimNo(String.valueOf(MASTER))).hasSize(1);
        assertThat(jdbc.queryForList("SELECT billingstatus FROM billing_history WHERE billingmaster_no=?", String.class, MASTER))
                .containsExactly(MSPReconcile.REJECTED);
        refusals.applyRefusal(refusal(MASTER, "0000006"));
        assertThat(refusals.findByOfficeClaimNo(String.valueOf(MASTER))).hasSize(2);
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo(MSPReconcile.REJECTED);
    }

    @Test
    void shouldDistinguishRenamedReplaysFromLaterSubmissions_whenSequenceRollsOver() {
        jdbc.update("UPDATE billingmaster SET paymentMethod='1' WHERE billingmaster_no=?", MASTER);
        String insert = "INSERT INTO log_teleplantx (billingmaster_no, sequence_no, claim) VALUES (?,5,?)";
        String prefix = "T999900000058123491234";
        jdbc.update(insert, MASTER, "C02" + prefix);
        refusals.applyRefusal(refusal(MASTER, "0000005"));
        jdbc.update("UPDATE billingmaster SET billingstatus='O' WHERE billingmaster_no=?", MASTER);
        entityManager.clear();
        jdbc.update(insert, MASTER, "N01" + prefix);
        var renamed = refusal(MASTER, "0000005");
        renamed.setFileName("renamed.txt");
        refusals.applyRefusal(renamed);
        assertThat(refusals.findByOfficeClaimNo(String.valueOf(MASTER))).hasSize(1);
        var additional = refusal(MASTER, "0000005");
        additional.setFileName("extra.txt");
        additional.setExp7("BG");
        refusals.applyRefusal(additional);
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo("O");
        assertThat(refusals.findByOfficeClaimNo(String.valueOf(MASTER))).hasSize(2);
        // A reused sequence is distinguishable when the originating centre changes.
        jdbc.update(insert, MASTER, "C02" + prefix.replace("T9999", "T9998"));
        for (int attempt = 0; attempt < 2; attempt++) {
            var later = refusal(MASTER, "0000005");
            later.setDataCentre("T9998");
            later.setExp1("DR");
            later.setExp2("  ");
            refusals.applyRefusal(later);
        }
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo(MSPReconcile.REJECTED);
        jdbc.update("DELETE FROM log_teleplantx WHERE billingmaster_no=?", MASTER);
        refusals.applyRefusal(refusal(MASTER, "0000005"));
        assertThat(refusals.findByOfficeClaimNo(String.valueOf(MASTER))).hasSize(3);
        assertThat(jdbc.queryForList("SELECT billingstatus FROM billing_history WHERE billingmaster_no=?", String.class, MASTER))
                .containsExactly(MSPReconcile.REJECTED, MSPReconcile.REJECTED);
    }

    @Test
    void shouldStopBeforeRejectingAgain_whenAnIdenticalRefusalArrivesAfterSequenceReuse() {
        jdbc.update("UPDATE billingmaster SET paymentMethod='1' WHERE billingmaster_no=?", MASTER);
        String insert = "INSERT INTO log_teleplantx (billingmaster_no, sequence_no, claim) VALUES (?,5,'C02T999900000058123491234')";
        jdbc.update(insert, MASTER);
        refusals.applyRefusal(refusal(MASTER, "0000005"));
        jdbc.update("UPDATE billingmaster SET billingstatus='O' WHERE billingmaster_no=?", MASTER);
        entityManager.clear();
        jdbc.update(insert, MASTER);
        var delayed = refusal(MASTER, "0000005");
        delayed.setFileName("delayed-copy.txt");
        assertThatThrownBy(() -> refusals.applyRefusal(delayed))
                .isInstanceOf(TeleplanC12Dao.UnconfirmedRefusalException.class);
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo("O");
        assertThat(refusals.findByOfficeClaimNo(String.valueOf(MASTER))).hasSize(1);
        assertThat(jdbc.queryForList("SELECT billingstatus FROM billing_history WHERE billingmaster_no=?", String.class, MASTER))
                .containsExactly(MSPReconcile.REJECTED);
    }

    @Test
    void shouldNotInferANewSubmissionFromAnotherExplanation_whenAnOlderLogWasPurged() {
        jdbc.update("UPDATE billingmaster SET paymentMethod='1' WHERE billingmaster_no=?", MASTER);
        String insert = "INSERT INTO log_teleplantx (billingmaster_no, sequence_no, claim) VALUES (?,5,'C02T999900000058123491234')";
        jdbc.update(insert, MASTER);
        refusals.applyRefusal(refusal(MASTER, "0000005"));
        jdbc.update("UPDATE billingmaster SET billingstatus='O' WHERE billingmaster_no=?", MASTER);
        entityManager.clear();
        jdbc.update("DELETE FROM log_teleplantx WHERE billingmaster_no=?", MASTER);
        jdbc.update(insert, MASTER);
        var extra = refusal(MASTER, "0000005");
        extra.setExp7("BG");
        assertThatThrownBy(() -> refusals.applyRefusal(extra))
                .isInstanceOf(TeleplanC12Dao.UnconfirmedRefusalException.class);
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo("O");
        assertThat(refusals.findByOfficeClaimNo(String.valueOf(MASTER))).hasSize(1);
    }

    private static String payment(int master) {
        return "S02T9999000000420261016P812341234569123420260424"
                + " ".repeat(69) + "0000050" + master + " ".repeat(96) + "IPL1005213" + " ".repeat(31);
    }

    @Test
    void shouldRollBackHeadersPaymentsAndHistory_whenARefusalInterruptsAMixedUpload() throws Exception {
        jdbc.update("UPDATE billingmaster SET paymentMethod='1' WHERE billingmaster_no=?", MASTER);
        master(MASTER + 1, "O", "20261015", "10.00");
        master(MASTER + 3, "O", "20261015", "10.00");
        jdbc.update("UPDATE billingmaster SET paymentMethod='1' WHERE billingmaster_no=?", MASTER + 3);
        var legacy = refusal(MASTER + 1, "0000005");
        refusals.persist(legacy);
        String accepted = "C12T999900000038123491234HADRFXABCDXYZZ" + (MASTER + 3) + " ".repeat(24);
        String detail = payment(MASTER);
        String conflict = "C12T999900000058123491234HADRFXABCDXYZZ" + (MASTER + 1) + " ".repeat(24);
        var response = processFile("mixed.txt", summary("81234"), detail, accepted, conflict, payment(MASTER + 2));
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getErrorMessage()).contains("No records from this file");
        new TransactionTemplate(transactions).executeWithoutResult(status -> assertThat(status.isRollbackOnly()).isTrue());
        // Prove the first C12 and its receipt were actually written before the later conflict.
        int acceptedId = jdbc.queryForObject("SELECT c12_id FROM teleplanC12 WHERE filename='mixed.txt'"
                + " AND t_officefolioclaimno=?", Integer.class, String.valueOf(MASTER + 3));
        String acceptedReceipt = "C12:" + acceptedId;
        assertThat(jdbc.queryForObject("SELECT result FROM teleplan_response_log WHERE transaction_no=?",
                String.class, acceptedReceipt)).isEqualTo("C12_RECORDED");
        assertThat(dao.findBillStatus(String.valueOf(MASTER + 3))).isEqualTo(MSPReconcile.REJECTED);
        String conflictReceipt = "C12:" + legacy.getId();
        TestTransaction.end();
        TestTransaction.start();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplanS21 WHERE filename='mixed.txt'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplanS00 WHERE filename='mixed.txt'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplanC12 WHERE t_officefolioclaimno IN (?,?)",
                Integer.class, String.valueOf(MASTER + 1), String.valueOf(MASTER + 3))).isZero();
        // Check the saved receipt IDs directly so an orphan would also fail the test.
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplan_response_log WHERE transaction_no IN (?,?)",
                Integer.class, acceptedReceipt, conflictReceipt)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billing_history WHERE billingmaster_no BETWEEN ? AND ?",
                Integer.class, MASTER, MASTER + 3)).isZero();

        // Model an operator reconciling the ambiguous detail, then retrying under a fresh name.
        seedOwnedBcRows();
        jdbc.update("UPDATE billingmaster SET paymentMethod='1' WHERE billingmaster_no=?", MASTER);
        master(MASTER + 1, MSPReconcile.SETTLED, "20261015", "10.00");
        master(MASTER + 2, "O", "20261015", "10.00");
        jdbc.update("UPDATE billingmaster SET paymentMethod='1' WHERE billingmaster_no=?", MASTER + 2);
        for (int attempt = 0; attempt < 2; attempt++) {
            var retried = processFile("reconciled.txt", summary("81234"), detail, conflict, payment(MASTER + 2),
                    payment(MASTER + 1), payment(MASTER + 3));
            assertThat(retried.getStatus()).isEqualTo(200);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplanS21 WHERE filename='reconciled.txt'", Integer.class)).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplanS00 WHERE filename='reconciled.txt'", Integer.class)).isEqualTo(4);
        assertThat(jdbc.queryForList("SELECT billingstatus FROM billing_history WHERE billingmaster_no BETWEEN ? AND ?",
                String.class, MASTER, MASTER + 3)).containsExactly(MSPReconcile.PAIDWITHEXP, MSPReconcile.PAIDWITHEXP);
        assertThat(dao.findBillStatus(String.valueOf(MASTER + 1))).isEqualTo(MSPReconcile.SETTLED);
    }

    @Test
    void shouldRequestManualReview_whenLegacyRefusalHasNoArchivedRejection() {
        refusals.persist(refusal(MASTER, "0000005"));
        assertThatThrownBy(() -> refusals.applyRefusal(refusal(MASTER, "0000005")))
                .isInstanceOf(TeleplanC12Dao.UnconfirmedRefusalException.class);
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo("O");
    }

    @Test
    void shouldRequireReconciliation_whenALocalEditMatchesAnUnconfirmedRefusal() {
        var legacy = refusal(MASTER, "0000043");
        refusals.persist(legacy);
        remittance("0000321", "20261016"); // The lower payment sequence is read last.
        jdbc.update("UPDATE billingmaster SET billingstatus=?, paymentMethod='1' WHERE billingmaster_no=?",
                MSPReconcile.REJECTED, MASTER);
        String folio = String.valueOf(MASTER);
        assertThat(new MSPReconcile().getMaxSeqNum(folio)).isEqualTo("0000043");
        new BillingHistoryDAO().createBillingHistoryArchive(folio);
        entityManager.flush();
        assertThat(jdbc.queryForList("SELECT seqNum FROM billing_history WHERE billingmaster_no=?",
                String.class, MASTER)).containsExactly("");
        jdbc.update("UPDATE billingmaster SET billingstatus='O' WHERE billingmaster_no=?", MASTER);
        entityManager.clear();

        assertThatThrownBy(() -> refusals.applyRefusal(refusal(MASTER, "0000043")))
                .isInstanceOf(TeleplanC12Dao.UnconfirmedRefusalException.class);
        assertThat(dao.findBillStatus(folio)).isEqualTo("O");
        assertThat(jdbc.queryForList("SELECT result FROM teleplan_response_log WHERE transaction_no=?",
                String.class, "C12:" + legacy.getId())).isEmpty();
        assertThat(jdbc.queryForList("SELECT billingstatus FROM billing_history WHERE billingmaster_no=?",
                String.class, MASTER)).containsExactly(MSPReconcile.REJECTED);
    }

    @Test
    void shouldRequireReconciliation_whenReassignedProviderSharesAPaymentSequence() {
        var legacy = refusal(MASTER, "0000042");
        refusals.persist(legacy);
        remittance("0000321", "20261016");
        remittance("0000221", "20261017");
        jdbc.update("UPDATE teleplanS00 SET t_dataseq='0000041' WHERE t_officeno=? AND t_payment='20261017'",
                String.valueOf(MASTER));
        jdbc.update("UPDATE billingmaster SET payee_no='88888', practitioner_no='99999', "
                + "billingstatus='R', paymentMethod='1' WHERE billingmaster_no=?", MASTER);
        String folio = String.valueOf(MASTER);
        assertThat(refusals.findByLocalClaimNo(folio)).isEmpty();
        assertThat(new MSPReconcile().getMaxSeqNum(folio)).isEqualTo("0000042");

        new BillingHistoryDAO().createBillingHistoryArchive(folio);
        entityManager.flush();
        assertThat(jdbc.queryForList("SELECT seqNum FROM billing_history WHERE billingmaster_no=?",
                String.class, MASTER)).containsExactly("");
        jdbc.update("UPDATE billingmaster SET payee_no='81234', practitioner_no='91234', billingstatus='O' "
                + "WHERE billingmaster_no=?", MASTER);
        entityManager.clear();

        assertThatThrownBy(() -> refusals.applyRefusal(refusal(MASTER, "0000042")))
                .isInstanceOf(TeleplanC12Dao.UnconfirmedRefusalException.class);
        assertThat(dao.findBillStatus(folio)).isEqualTo("O");
        assertThat(jdbc.queryForList("SELECT result FROM teleplan_response_log WHERE transaction_no=?",
                String.class, "C12:" + legacy.getId())).isEmpty();
    }

    @Test
    void shouldRetainThePaymentSequence_whenOnlyAnEarlierRefusalIsUnconfirmed() {
        refusals.persist(refusal(MASTER, "0000041"));
        remittance("0000321", "20261016");
        jdbc.update("UPDATE billingmaster SET billingstatus=?, paymentMethod='1' WHERE billingmaster_no=?",
                MSPReconcile.REJECTED, MASTER);

        new BillingHistoryDAO().createBillingHistoryArchive(String.valueOf(MASTER));
        entityManager.flush();

        assertThat(jdbc.queryForList("SELECT seqNum FROM billing_history WHERE billingmaster_no=?",
                String.class, MASTER)).containsExactly("0000042");
    }

    @Test
    void shouldPreserveCorrection_whenLegacyRefusalHasAnArchivedRejection() {
        var old = refusal(MASTER, "0000005");
        old.setFileName("old.txt");
        refusals.persist(old);
        jdbc.update("INSERT INTO billing_history (billingmaster_no, billingstatus, seqNum) VALUES (?,?,'0000005')",
                MASTER, MSPReconcile.REJECTED);
        assertThat(refusals.hasUnconfirmedRefusal(MASTER, "0000005")).isFalse();
        refusals.applyRefusal(refusal(MASTER, "0000005"));
        assertThat(refusals.hasUnconfirmedRefusal(MASTER, "0000005")).isFalse();
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo("O");
        assertThat(refusals.findByOfficeClaimNo(String.valueOf(MASTER))).hasSize(1);
        assertThat(jdbc.queryForList("SELECT result FROM teleplan_response_log WHERE transaction_no=?",
                String.class, "C12:" + old.getId())).containsExactly("C12_RECORDED");
    }

    @Test
    void shouldReadTheCommittedReceipt_whenASettledClaimIsImportedFromOverlappingSnapshots() throws Exception {
        // Let the action open its production transaction instead of joining the test's.
        TestTransaction.end();
        int masterId = MASTER + 18;
        String folio = String.valueOf(masterId);
        String filename = "second-refusal.txt";
        var separate = new TransactionTemplate(transactions);
        separate.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
        separate.executeWithoutResult(status -> master(masterId, MSPReconcile.SETTLED, "20261015", "10.00"));
        try {
            // Deterministically commit one upload on a second connection between the
            // real S21 lookup and the first C12 of the file under test.
            var headers = Mockito.mock(TeleplanS21Dao.class, org.mockito.AdditionalAnswers.delegatesTo(summaries));
            Mockito.doAnswer(call -> {
                var rows = summaries.findByFilenamePaymentPayeeNo(filename, "20261016", "81234");
                Long connection = jdbc.queryForObject("SELECT CONNECTION_ID()", Long.class);
                separate.executeWithoutResult(first -> {
                    assertThat(jdbc.queryForObject("SELECT CONNECTION_ID()", Long.class)).isNotEqualTo(connection);
                    refusals.applyRefusal(refusal(masterId, "0000005"));
                });
                return rows;
            }).when(headers).findByFilenamePaymentPayeeNo(filename, "20261016", "81234");
            String line = "C12T999900000058123491234HADRFXABCDXYZZ" + folio + " ".repeat(24);
            assertThat(processFile(filename, headers, summary("81234"), line, line.replace("XYZZ", "XYBG"))
                    .getStatus()).isEqualTo(200);
            Mockito.verify(headers).findByFilenamePaymentPayeeNo(filename, "20261016", "81234");
            separate.executeWithoutResult(check -> {
                assertThat(refusals.findByOfficeClaimNo(folio)).extracting(TeleplanC12::getExp7)
                        .containsExactlyInAnyOrder("ZZ", "BG");
                assertThat(jdbc.queryForObject("SELECT count(*) FROM teleplan_response_log r JOIN teleplanC12 c"
                        + " ON r.transaction_no=CONCAT('C12:', c.c12_id) WHERE c.t_officefolioclaimno=?",
                        Integer.class, folio)).isEqualTo(2);
                assertThat(jdbc.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no=?",
                        String.class, masterId)).isEqualTo(MSPReconcile.SETTLED);
            });
        } finally {
            separate.executeWithoutResult(cleanup -> {
                jdbc.update("DELETE r FROM teleplan_response_log r JOIN teleplanC12 c ON r.transaction_no=CONCAT('C12:', c.c12_id)"
                        + " WHERE r.result='C12_RECORDED' AND c.t_officefolioclaimno=?", folio);
                jdbc.update("DELETE FROM teleplanC12 WHERE t_officefolioclaimno=?", folio);
                jdbc.update("DELETE FROM teleplanS21 WHERE filename=?", filename);
                jdbc.update("DELETE FROM billingmaster WHERE billingmaster_no=?", masterId);
            });
            TestTransaction.start();
        }
    }

    // Use the production writer and log DAO in the fixture transaction. A single WCB service
    // with a report produces four C02/N01 pairs on the same folio, even across rollover.
    private java.util.List<String> workSafeRefusals(int lastSequence) throws Exception {
        return workSafeRefusals(lastSequence, false);
    }

    @Test
    void shouldWriteAllFourNotes_whenTheReportIsAnAdditionalFee() throws Exception {
        assertThat(workSafeRefusals(1000, true)).hasSize(4);
    }

    private java.util.List<String> workSafeRefusals(int lastSequence, boolean extra) throws Exception {
        jdbc.update("UPDATE billing SET billingtype='WCB', appointment_no=0, clinic_no=0 WHERE billing_no=?", BILL);
        jdbc.update("UPDATE billingmaster SET paymentMethod=1, billing_unit='1', billing_code='19937',"
                + " demographic_no=985546, appointment_no=0, dx_code1='250' WHERE billingmaster_no=?", MASTER);
        jdbc.update("INSERT INTO wcb (billing_no,demographic_no,provider_no,formCreated,formEdited,status,"
                + "w_feeitem,w_reporttype,w_problem,w_clinicinfo,w_servicedate,w_doi,w_duration,w_estimatedate,w_workdate)"
                + " VALUES (?,985546,'BC54',NOW(),NOW(),'O','19937','P','','TEST','2026-10-15','2026-10-14',1,'2026-10-17','2026-10-18')", BILL);
        if (extra) {
            jdbc.update("UPDATE wcb SET w_feeitem='19950', w_extrafeeitem='19937' WHERE billing_no=?", BILL);
        }
        var worker = new Demographic();
        worker.setHin("9012372173");
        var patients = Mockito.mock(DemographicManager.class);
        Mockito.when(patients.getDemographic(Mockito.any(), Mockito.eq("985546"))).thenReturn(worker);
        var provider = new ProviderData();
        provider.setOhip_no("91234");
        var writerProperties = CarlosProperties.getInstance();
        Object previous = writerProperties.setProperty("dataCenterId", "T9999");
        try {
            var propertyDao = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.PropertyDao.class);
            new TeleplanSequenceDAO(propertyDao).saveUpdateSequence(lastSequence);
            var writer = new TeleplanFileWriter(
                    dao,
                    patients,
                    io.github.carlos_emr.carlos.utility.SpringUtils.getBean(BillingDao.class),
                    io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao.class),
                    io.github.carlos_emr.carlos.utility.SpringUtils.getBean(BillingServiceDao.class),
                    propertyDao);
            var batch = writer.getSubmission(null, false, new ProviderData[]{provider}, "T9999");
            batch.commitLog(io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.billing.CA.BC.dao.LogTeleplanTxDao.class));
            entityManager.flush();
            entityManager.clear();
            jdbc.update("UPDATE billingmaster SET billingstatus='B' WHERE billingmaster_no=?", MASTER);
            var replies = batch.getMspFile().lines().filter(s -> s.startsWith("C02"))
                    .map(s -> "C12" + s.substring(3, 25) + "HADRFXABCDXYZZ" + s.substring(139, 146) + " ".repeat(24))
                    .toList();
            assertThat(replies).hasSize(4);
            return replies;
        } finally {
            if (previous == null) writerProperties.remove("dataCenterId");
            else writerProperties.put("dataCenterId", previous);
        }
    }

    @Test
    void shouldUseOnlyTheLinkedWorkSafeReport_forDisplayAndSettlement() {
        // Read the same uncommitted fixtures for both parts of the correction.
        BillingmasterDAO reports = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(dao);
        jdbc.update("UPDATE billingmaster SET demographic_no=985546, wcb_id=0 WHERE billingmaster_no=?", MASTER);
        jdbc.update("INSERT INTO wcb (billing_no,demographic_no,status,w_clinicinfo) VALUES (?,985546,'C','archive')", BILL);
        int archived = jdbc.queryForObject("SELECT id FROM wcb WHERE billing_no=?", Integer.class, BILL);
        assertThat(dao.lockWcbCorrectionFormId(MASTER)).isEqualTo(archived);
        jdbc.update("INSERT INTO wcb (billing_no,demographic_no,status,w_clinicinfo) VALUES (?,985546,'W','active')", BILL);
        int active = jdbc.queryForObject("SELECT id FROM wcb WHERE billing_no=? AND status='W'", Integer.class, BILL);
        assertThat(dao.lockWcbCorrectionFormId(MASTER)).isEqualTo(active);
        assertThat(reports.select_user_bill_report_wcb(MASTER)).singleElement().satisfies(row ->
                assertThat(((Number) row[61]).intValue()).isEqualTo(active));

        jdbc.update("UPDATE wcb SET status='O' WHERE id=?", archived);
        assertThat(dao.lockWcbCorrectionFormId(MASTER)).isNull();
        assertThat(reports.select_user_bill_report_wcb(MASTER)).isEmpty();
        jdbc.update("UPDATE billingmaster SET wcb_id=? WHERE billingmaster_no=?", active, MASTER);
        jdbc.update("UPDATE wcb SET billing_no=0 WHERE id=?", active);
        master(MASTER + 1, "W", "20261015", "7.25");
        jdbc.update("UPDATE billingmaster SET wcb_id=?,demographic_no=985546,billing_code='19937' WHERE billingmaster_no=?",
                active, MASTER + 1);
        jdbc.update("UPDATE billingmaster SET bill_amount='12.34',billing_code='19950' WHERE billingmaster_no=?", MASTER);
        jdbc.update("UPDATE wcb SET bill_amount='12.34',w_feeitem='19950',w_extrafeeitem='19937' WHERE id=?", active);
        assertThat(reports.select_user_bill_report_wcb(MASTER).getFirst()[14].toString()).isEqualTo("12.34");
        assertThat(reports.select_user_bill_report_wcb(MASTER + 1).getFirst()[14].toString()).isEqualTo("7.25");
        assertThat(dao.lockWcbCorrectionFormId(MASTER)).isEqualTo(active);
        assertThat(reports.select_user_bill_report_wcb(MASTER)).singleElement().satisfies(row ->
                assertThat(((Number) row[61]).intValue()).isEqualTo(active));
        jdbc.update("UPDATE wcb SET demographic_no=demographic_no+1 WHERE id=?", active);
        assertThat(dao.lockWcbCorrectionFormId(MASTER)).isNull();
        assertThat(reports.select_user_bill_report_wcb(MASTER)).isEmpty();
    }

    @Test
    void shouldImportTheBilledRefusalAndPayment_whenWorkSafeContinuationsFollowTheFee() throws Exception {
        var replies = workSafeRefusals(9_999_997);
        master(MASTER + 1, "O", "20261015", "10.00");
        jdbc.update("UPDATE billingmaster SET paymentMethod=1 WHERE billingmaster_no=?", MASTER + 1);
        upload(summary("81234"), payment(MASTER + 1), replies.getFirst());
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo(MSPReconcile.REJECTED);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplanS00 WHERE t_officeno=?", Integer.class,
                String.valueOf(MASTER + 1))).isOne();
        jdbc.update("UPDATE billingmaster SET billingstatus='O' WHERE billingmaster_no=?", MASTER);
        entityManager.clear();
        // Even a new explanation on another line of this form must preserve a later correction.
        upload(replies.toArray(String[]::new));
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo("O");
        assertThat(jdbc.queryForList("SELECT seqNum FROM billing_history WHERE billingmaster_no=?", String.class, MASTER))
                .containsExactly("9999999");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplanC12 c JOIN teleplan_response_log r"
                + " ON r.transaction_no=CONCAT('C12:',c.c12_id) JOIN log_teleplantx l ON r.msgs=CONCAT('log_teleplantx:',l.log_no)"
                + " WHERE l.billingmaster_no=? AND l.sequence_no=c.t_dataseq", Integer.class, MASTER)).isEqualTo(4);
    }

    @Test
    void shouldApplyOneRejection_whenTheFirstWorkSafeReplyIsAContinuation() throws Exception {
        var replies = workSafeRefusals(400);
        upload(replies.get(1), replies.getFirst(), replies.getLast());
        assertThat(jdbc.queryForList("SELECT seqNum FROM billing_history WHERE billingmaster_no=?", String.class, MASTER))
                .containsExactly("0000404");
        assertThat(refusals.findByOfficeClaimNo(String.valueOf(MASTER))).hasSize(3);
    }

    @Test
    void shouldRequireIntactNotesAndSequences_whenMatchingAWorkSafeRefusal() throws Exception {
        var replies = workSafeRefusals(400);
        String change = "UPDATE log_teleplantx SET claim=INSERT(claim,9,18,?) WHERE billingmaster_no=? AND sequence_no=403";
        assertThat(jdbc.update(change, "00004038123491234B", MASTER)).isOne();
        assertThat(processFile("other-note.txt", replies.getFirst()).getStatus()).isEqualTo(409);
        assertThat(jdbc.update(change, "00009038123491234W", MASTER)).isOne();
        assertThat(processFile("sequence-gap.txt", replies.getFirst()).getStatus()).isEqualTo(409);
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo("B");
        assertThat(refusals.findByOfficeClaimNo(String.valueOf(MASTER))).isEmpty();
    }

    @Test
    void shouldKeepALaterSubmissionBilled_whenAWorkSafeFormIsResubmitted() throws Exception {
        var first = workSafeRefusals(400);
        jdbc.update("UPDATE billingmaster SET billingstatus='O' WHERE billingmaster_no=?", MASTER);
        jdbc.update("DELETE FROM wcb WHERE billing_no=?", BILL);
        var current = workSafeRefusals(500);
        assertThat(processFile("old-form.txt", first.getFirst()).getStatus()).isEqualTo(409);
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo("B");
        assertThat(refusals.findByOfficeClaimNo(String.valueOf(MASTER))).isEmpty();
        assertThat(current.getFirst()).isNotEqualTo(first.getFirst());
    }

    @Test
    void shouldKeepTheCurrentSubmissionOpen_whenTheFirstRefusalTargetsAnOlderSequence() throws Exception {
        // The transmission ID, not the seven-digit sequence, orders claims across rollover.
        jdbc.update("UPDATE billingmaster SET paymentMethod='1' WHERE billingmaster_no=?", MASTER);
        String insert = "INSERT INTO log_teleplantx (billingmaster_no, sequence_no, claim) VALUES (?,?,?)";
        jdbc.update(insert, MASTER, 9999999, "C02T999999999998123491234");
        jdbc.update(insert, MASTER, 1, "C02T999900000018123491234");
        jdbc.update(insert, MASTER, 2, "N01T999900000028123491234");
        String old = "C12T999999999998123491234HADRFXABCDXYZZ" + MASTER + " ".repeat(24);
        var response = processFile("late-first.txt", old);
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo("O");
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getErrorMessage()).contains("Review the claim history");
        assertThat(refusals.findByOfficeClaimNo(String.valueOf(MASTER))).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billing_history WHERE billingmaster_no=?",
                Integer.class, MASTER)).isZero();
        // The note following the current C02 must not prevent a genuine refusal.
        upload(old.substring(0, 8) + "0000001" + old.substring(15));
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo(MSPReconcile.REJECTED);
        assertThat(refusals.findByOfficeClaimNo(String.valueOf(MASTER))).hasSize(1);
    }

    @Test
    void shouldRecoverFolioAndSequenceFromC02_whenOlderLegacyLogsLackMetadata() throws Exception {
        jdbc.update("UPDATE billingmaster SET paymentMethod='1' WHERE billingmaster_no=?", MASTER);
        String suffix = " ".repeat(114) + MASTER + " ".repeat(278);
        String older = "T999900000428123491234";
        String newer = "T999900000458123491234";
        jdbc.update("INSERT INTO log_teleplantx (billingmaster_no, sequence_no, claim) VALUES"
                + " (0,0,?), (NULL,NULL,?), (0,0,?)", "C02" + older + suffix, "C02" + newer + suffix,
                "C02" + newer + suffix.replace(String.valueOf(MASTER), String.valueOf(MASTER + 1)));
        String tail = "HADRFXABCDXYZZ" + MASTER + " ".repeat(24);
        assertThat(processFile("late.txt", "C12" + older + tail).getStatus()).isEqualTo(409);
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo("O");
        assertThat(processFile("current.txt", "C12" + newer + tail).getStatus()).isEqualTo(200);
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo(MSPReconcile.REJECTED);
        assertThat(jdbc.queryForObject("SELECT r.msgs FROM teleplan_response_log r JOIN teleplanC12 c"
                + " ON r.transaction_no=CONCAT('C12:',c.c12_id) WHERE c.filename='current.txt'", String.class))
                .isEqualTo(jdbc.queryForObject("SELECT CONCAT('log_teleplantx:',log_no) FROM log_teleplantx"
                        + " WHERE claim=?", String.class, "C02" + newer + suffix));
    }

    @Test
    void shouldArchiveTheIncomingSequence_whenAClaimHasAnOlderRemittance() throws Exception {
        jdbc.update("UPDATE billingmaster SET paymentMethod='1' WHERE billingmaster_no=?", MASTER);
        jdbc.update("INSERT INTO teleplanS00 (s21_id,t_officeno,t_s00type,t_practitionerno,t_payeeno,t_dataseq)"
                + " VALUES (123,?,'S03','91234','81234','0000042')", String.valueOf(MASTER));
        upload("C12T999900000458123491234HADRFXABCDXYZZ" + MASTER + " ".repeat(24));
        assertThat(jdbc.queryForObject("SELECT seqNum FROM billing_history WHERE billingmaster_no=?"
                + " AND billingstatus='R'", String.class, MASTER)).isEqualTo("0000045");
        // A subsequent payment can roll over to a smaller sequence.
        assertThat(processFile("paid.txt", summary("81234"), payment(MASTER)).getStatus()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT seqNum FROM billing_history WHERE billingmaster_no=?"
                + " AND billingstatus=?", String.class, MASTER, MSPReconcile.PAIDWITHEXP)).isEqualTo("0000004");
    }

    private static String[] splitAdjustments() {
        String first = summary("81234");
        String second = first.substring(0, 8) + "0000002" + first.substring(15);
        String amounts = "MSP DEDUCTION" + " ".repeat(7) + "G0100000500"
                + "00001000000000100000000050000000010000000150}000000200" + " ".repeat(32);
        return new String[]{first, "S23T9999000000320261016A8123412345605123456789012" + amounts,
                second, "S24T9999000000420261016S8123412345606999999999999" + amounts};
    }

    @Test
    void shouldStopBeforeRepostingAdjustments_whenAnOlderImportCombinedSplitSummaries() throws Exception {
        String filename = "legacy-adjustments.txt";
        String[] records = splitAdjustments();
        // Previously the importer reused the first header and kept writing both groups.
        assertThat(processFile(filename, records[0], records[1], records[3]).getStatus()).isEqualTo(200);
        jdbc.update("UPDATE teleplanS23 SET t_payeeno=NULL WHERE filename=?", filename);
        var response = processFile(filename, records);
        assertThat(jdbc.queryForList("SELECT t_s23type FROM teleplanS23 WHERE filename=? ORDER BY s23_id",
                String.class, filename)).containsExactly("S23", "S24");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplanS21 WHERE filename=?",
                Integer.class, filename)).isOne();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getErrorMessage()).contains("Review the split summaries");
    }

    @Test
    void shouldRollBackRenamedAdjustments_whenTheOriginalPayeeWasStoredOnlyOnTheSummary() throws Exception {
        TestTransaction.end();
        try {
            String[] records = splitAdjustments();
            assertThat(processFile("original.txt", records).getStatus()).isEqualTo(200);
            jdbc.update("UPDATE teleplanS23 SET t_payeeno=NULL WHERE filename='original.txt'");
            String extra = records[1].replace("123456789012", "123456789013");
            for (String repeated : java.util.List.of(records[1], records[3])) {
                // Even a conflict after a new adjustment must roll back the entire attempt.
                var response = processFile("copy.txt", records[0], extra, repeated);
                assertThat(response.getStatus()).isEqualTo(409);
                assertThat(response.getErrorMessage()).contains("adjustment is already recorded");
            }
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplanS21 WHERE filename='copy.txt'",
                    Integer.class)).isZero();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplanS23 WHERE filename='copy.txt'",
                    Integer.class)).isZero();
            assertThat(processFile("distinct.txt", records[0], extra).getStatus()).isEqualTo(200);
            assertThat(processFile("later.txt", records[0].replace("20261016", "20261017"),
                    records[1].replace("20261016", "20261017")).getStatus()).isEqualTo(200);
        } finally {
            jdbc.update("DELETE FROM teleplanS23 WHERE filename IN ('original.txt','copy.txt','distinct.txt','later.txt')");
            jdbc.update("DELETE FROM teleplanS21 WHERE filename IN ('original.txt','copy.txt','distinct.txt','later.txt')");
            TestTransaction.start();
        }
    }

    @Test
    void shouldSerializeSplitSummaries_whenConcurrentImportsHaveOnlyAdjustments() throws Exception {
        TestTransaction.end();
        String filename = "parallel-summary.txt";
        String[] records = splitAdjustments();
        var writer = new TransactionTemplate(transactions);
        writer.setIsolationLevel(TransactionTemplate.ISOLATION_READ_COMMITTED);
        try {
            var competing = writer.execute(firstTx -> {
                try (var workers = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
                    assertThat(processFile(filename, records).getStatus()).isEqualTo(200);
                    // The first action finished reading but its two summaries are not committed yet.
                    var renamed = workers.submit(() -> processFile("parallel-copy.txt", records))
                            .get(15, java.util.concurrent.TimeUnit.SECONDS);
                    assertThat(renamed.getStatus()).isEqualTo(409);
                    assertThat(renamed.getErrorMessage()).contains("Another import");
                    return workers.submit(() -> processFile(filename, records))
                            .get(15, java.util.concurrent.TimeUnit.SECONDS);
                } catch (Exception failure) {
                    throw new AssertionError(failure);
                }
            });
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplanS23 WHERE filename=?",
                    Integer.class, filename)).isEqualTo(2);
            assertThat(competing.getStatus()).isEqualTo(409);
            assertThat(competing.getErrorMessage()).contains("Another import");
            var duplicate = processFile("parallel-copy.txt", records);
            assertThat(duplicate.getStatus()).isEqualTo(409);
            assertThat(duplicate.getErrorMessage()).contains("adjustment is already recorded");
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplanS21 WHERE filename='parallel-copy.txt'",
                    Integer.class)).isZero();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplanS23 WHERE filename='parallel-copy.txt'",
                    Integer.class)).isZero();
            assertThat(processFile(filename, records).getStatus()).isEqualTo(200);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplanS21 WHERE filename=?",
                    Integer.class, filename)).isEqualTo(2);
            assertThat(jdbc.queryForList("SELECT t_s23type FROM teleplanS23 WHERE filename=? ORDER BY s21_id",
                    String.class, filename)).containsExactly("S23", "S24");
        } finally {
            writer.executeWithoutResult(cleanup -> {
                jdbc.update("DELETE FROM teleplanS23 WHERE filename IN (?, 'parallel-copy.txt')", filename);
                jdbc.update("DELETE FROM teleplanS21 WHERE filename IN (?, 'parallel-copy.txt')", filename);
            });
            TestTransaction.start();
        }
    }

    @Test
    void shouldSerializeOverlappingRefusals_whenTheFolioHasNoLocalClaim() throws Exception {
        verifyOverlappingUploads(false);
    }

    @Test
    void shouldPreventDoublePayment_whenARenamedMixedFileIsRetriedAfterContention() throws Exception {
        verifyOverlappingUploads(true);
    }

    private void verifyOverlappingUploads(boolean mixed) throws Exception {
        TestTransaction.end();
        String folio = String.valueOf(MASTER + 19);
        String line = "C12T999900000058123491234HADRFXABCDXYZZ" + folio + " ".repeat(24);
        String extra = line.replace("XYZZ", "XYBG");
        String[] original = mixed ? new String[]{summary("81234"), line, payment(MASTER)}
                : new String[]{summary("81234"), line};
        String[] replay = mixed ? original : new String[]{summary("81234"), line, extra};
        var writer = new TransactionTemplate(transactions);
        writer.setIsolationLevel(TransactionTemplate.ISOLATION_READ_COMMITTED);
        try {
            writer.executeWithoutResult(first -> {
                if (mixed) {
                    seedOwnedBcRows();
                    jdbc.update("UPDATE billingmaster SET paymentMethod='1' WHERE billingmaster_no=?", MASTER);
                }
                Long connection = jdbc.queryForObject("SELECT CONNECTION_ID()", Long.class);
                try {
                    assertThat(processFile("first-unmatched.txt", original).getStatus()).isEqualTo(200);
                    // The first action has returned but its surrounding transaction still owns the lock.
                    try (var workers = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
                        var headers = Mockito.mock(TeleplanS21Dao.class, org.mockito.AdditionalAnswers.delegatesTo(summaries));
                        Mockito.doAnswer(call -> {
                            assertThat(jdbc.queryForObject("SELECT CONNECTION_ID()", Long.class)).isNotEqualTo(connection);
                            return summaries.findByFilenamePaymentPayeeNo("parallel.txt", "20261016", "81234");
                        }).when(headers).findByFilenamePaymentPayeeNo("parallel.txt", "20261016", "81234");
                        var other = workers.submit(() -> processFile("parallel.txt", headers, replay))
                                .get(15, java.util.concurrent.TimeUnit.SECONDS);
                        Mockito.verify(headers).findByFilenamePaymentPayeeNo("parallel.txt", "20261016", "81234");
                        assertThat(other.getStatus()).isEqualTo(409);
                        assertThat(other.getErrorMessage()).contains("No records", "retry");
                    }
                } catch (Exception failure) {
                    throw new AssertionError(failure);
                }
            });
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplanS21 WHERE filename='parallel.txt'",
                    Integer.class)).isZero();
            var retry = processFile("retry-unmatched.txt", replay);
            if (mixed) {
                // A changed amount does not establish a second payment. The new
                // refusal in the same file must roll back together with that attempt.
                var changed = processFile("changed-mixed.txt", summary("81234"), extra,
                        payment(MASTER).replace("0000050", "0000060"));
                assertThat(changed.getStatus()).isEqualTo(409);
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplanS00 WHERE t_officeno=?",
                        Integer.class, String.valueOf(MASTER))).isOne();
                assertThat(jdbc.queryForList("SELECT billingstatus FROM billing_history WHERE billingmaster_no=?",
                        String.class, MASTER)).containsExactly(MSPReconcile.PAIDWITHEXP);
                assertThat(new MSPReconcile(true).getAmountOwing(String.valueOf(MASTER), "10.00", "MSP")).isEqualTo(9.50);
                assertThat(retry.getStatus()).isEqualTo(409);
                assertThat(retry.getErrorMessage()).contains("already", "payment");
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM teleplanS21 WHERE filename='retry-unmatched.txt'",
                        Integer.class)).isZero();
            } else {
                assertThat(retry.getStatus()).isEqualTo(200);
            }
            assertThat(refusals.findByOfficeClaimNo(folio)).extracting(TeleplanC12::getExp7)
                    .containsExactlyInAnyOrder(mixed ? new String[]{"ZZ"} : new String[]{"ZZ", "BG"});
            assertThat(jdbc.queryForObject("SELECT count(*) FROM teleplan_response_log r JOIN teleplanC12 c"
                    + " ON r.transaction_no=CONCAT('C12:', c.c12_id) WHERE c.t_officefolioclaimno=?",
                    Integer.class, folio)).isEqualTo(mixed ? 1 : 2);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billing_history WHERE billingmaster_no=?",
                    Integer.class, folio)).isZero();
            if (mixed) {
                String nextDate = "20261017";
                assertThat(processFile("next-payment.txt", summary("81234").replace("20261016", nextDate),
                        payment(MASTER).replace("20261016", nextDate)).getStatus()).isEqualTo(200);
                assertThat(new MSPReconcile(true).getAmountOwing(String.valueOf(MASTER), "10.00", "MSP")).isEqualTo(9.00);
            }
        } finally {
            writer.executeWithoutResult(cleanup -> {
                jdbc.update("DELETE r FROM teleplan_response_log r JOIN teleplanC12 c ON r.transaction_no=CONCAT('C12:', c.c12_id)"
                        + " WHERE r.result='C12_RECORDED' AND c.t_officefolioclaimno=?", folio);
                jdbc.update("DELETE FROM teleplanC12 WHERE t_officefolioclaimno=?", folio);
                if (mixed) {
                    jdbc.update("DELETE FROM teleplanS00 WHERE t_officeno=?", String.valueOf(MASTER));
                    jdbc.update("DELETE FROM billing_history WHERE billingmaster_no=?", MASTER);
                    jdbc.update("DELETE FROM billingmaster WHERE billingmaster_no=?", MASTER);
                    jdbc.update("DELETE FROM billing WHERE billing_no=?", BILL);
                    jdbc.update("DELETE FROM demographic WHERE demographic_no=985546");
                    jdbc.update("DELETE FROM provider WHERE provider_no IN ('BC54','BC55')");
                }
                jdbc.update("DELETE FROM teleplanS21 WHERE filename IN "
                        + "('first-unmatched.txt','parallel.txt','retry-unmatched.txt','changed-mixed.txt','next-payment.txt')");
            });
            TestTransaction.start();
        }
    }

    @Test
    void shouldRetainRefusalsForManualReview_whenTheClaimIsSettledOrMissing() {
        jdbc.update("UPDATE billingmaster SET billingstatus=? WHERE billingmaster_no=?", MSPReconcile.SETTLED, MASTER);
        // The settled claim has a pre-receipt detail. There is no rejection to restore.
        refusals.persist(refusal(MASTER, "0000005"));
        for (int master : new int[]{MASTER, MASTER + 1}) {
            refusals.applyRefusal(refusal(master, "0000005"));
            refusals.applyRefusal(refusal(master, "0000005"));
            assertThat(refusals.findByOfficeClaimNo(String.valueOf(master))).hasSize(1);
        }
        assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo(MSPReconcile.SETTLED);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billing_history WHERE billingmaster_no=?", Integer.class, MASTER)).isZero();
    }

    @Test
    void shouldKeepRefusalsForManualReview_whenOnlyTheLocalFolioMatches() {
        TeleplanC12 otherPayee = refusal(MASTER, "0000007");
        otherPayee.setPayeeNo("54321");
        TeleplanC12 otherPractitioner = refusal(MASTER, "0000008");
        otherPractitioner.setPractitionerNo("98765");
        for (var row : java.util.List.of(otherPayee, otherPractitioner)) {
            refusals.applyRefusal(row);
            assertThat(dao.findBillStatus(String.valueOf(MASTER))).isEqualTo("O");
        }
        assertThat(refusals.findByOfficeClaimNo(String.valueOf(MASTER))).hasSize(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billing_history WHERE billingmaster_no=?", Integer.class, MASTER))
                .isZero();
    }

    @Test
    void shouldExcludeUnrelatedRefusalsFromLocalReports_whenFoliosCoincide() throws Exception {
        String folio = String.valueOf(MASTER);
        String suffix = " ".repeat(12) + folio + " ".repeat(24);
        String otherPayee = "C12T999900000075432191234HA" + suffix;
        String otherPractitioner = "C12T999900000088123498765DR" + suffix;
        upload(otherPayee, otherPractitioner);
        var reconcile = new MSPReconcile(true);
        assertThat(refusals.findByOfficeClaimNo(folio)).hasSize(2);
        jdbc.update("INSERT INTO teleplanC12 (t_officefolioclaimno) VALUES ('BAD1234')");
        assertThat(reconcile.currentC12Records()).doesNotContainKey(folio);
        assertThat(reconcile.getSkippedC12Count()).isOne();
        assertThat(reconcile.getSequenceNumbers(folio)).isEmpty();
        assertThat(reconcile.getAllC12Records(folio)).isEmpty();
        assertThat(refusals.findRejected()).isEmpty();
        assertThat(refusals.select_c12_record("O", folio)).isEmpty();
        jdbc.update("UPDATE billingmaster SET demographic_no=985546 WHERE billingmaster_no=?", MASTER);
        jdbc.update("INSERT INTO wcb (billing_no, demographic_no) VALUES (?,985546)", BILL);
        // The report DAO normally starts a separate transaction. Read the uncommitted fixtures here.
        BillingmasterDAO reports = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(dao);
        assertThat(reports.select_user_bill_report_wcb(MASTER)).singleElement().satisfies(row -> assertThat(row[18]).isNull());

        jdbc.update("UPDATE billingmaster SET paymentMethod='1' WHERE billingmaster_no=?", MASTER);
        entityManager.clear(); // Reload JDBC fixture changes before the rejection updates the mapped claim.
        upload("C12T999900000098123491234FX" + suffix);
        entityManager.clear();
        assertThat(reconcile.currentC12Records()).containsEntry(folio, "FX ");
        assertThat(reconcile.getSequenceNumbers(folio)).containsExactly("0000009");
        assertThat(reconcile.getAllC12Records(folio)).singleElement().asString().contains("FX");
        assertThat(refusals.findRejected()).hasSize(1);
        assertThat(reports.select_user_bill_report_wcb(MASTER)).singleElement().satisfies(row -> assertThat(row[18]).isEqualTo("0000009"));
        assertThat(refusals.select_c12_record("O", folio)).extracting(TeleplanC12::getExp1).containsExactly("FX");
    }

    @Test
    void shouldRetainSeparatePreEditExplanations_whenVendorTestRefusalsShareASequence() throws Exception {
        // §1.12 returns one C12 per error in vendor testing. SQL CHAR fields lose trailing spaces.
        String prefix = "C12T999900000058123491234";
        String suffix = " ".repeat(12) + MASTER + " ".repeat(24);
        String[] lines = {prefix + "HA" + suffix, prefix + "DR" + suffix, prefix + "FX" + suffix};
        upload(lines);
        entityManager.clear();
        upload(lines);
        assertThat(refusals.findByOfficeClaimNo(String.valueOf(MASTER)))
                .extracting(TeleplanC12::getExp1).containsExactlyInAnyOrder("HA", "DR", "FX");
        assertThat(jdbc.queryForList("SELECT billingstatus FROM billing_history WHERE billingmaster_no=?", String.class, MASTER))
                .containsExactly(MSPReconcile.REJECTED);
    }

    @Test
    void shouldRollBackTheRefusalAndStatus_whenHistoryCannotBeArchived() {
        // Remove the parent so the history lookup fails after the refusal and status have been flushed.
        jdbc.update("DELETE FROM billing WHERE billing_no=?", BILL);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            assertThat(status.isRollbackOnly()).isFalse();
            assertThatThrownBy(() -> refusals.applyRefusal(refusal(MASTER, "0000005")))
                    .hasMessageContaining("Archive Not Created");
            assertThat(status.isRollbackOnly()).isTrue();
            status.setRollbackOnly();
        });
    }

    @Test
    void shouldKeepOverpunchedRefundsAndProviderRestriction_forPayments() {
        remittance("000123M", "20261016");
        var report = new MSPReconcile(true).getPayments("BC54", "81234", "BC54", "2026-10-16", "2026-10-16",
                false, false, true, false);
        assertThat(report.list).singleElement().satisfies(value -> {
            MSPBill bill = (MSPBill) value;
            assertThat(bill.amount).isEqualTo("-12.34");
            assertThat(bill.type).isEqualTo("RFD");
            assertThat(bill.seqNum).isEqualTo("0000042");
        });
        assertThatThrownBy(() -> dao.findBcPayments("BC54", "81234", "missing", "", "", false, false, true, false))
                .isInstanceOf(BillingmasterDAO.MissingBcPaymentProviderException.class).hasMessage("Provider must have ohip no!");
        assertThatThrownBy(() -> new MSPReconcile().getPayments("BC54", "81234", "missing", "", "", false, false, true, false))
                .isInstanceOf(BillingmasterDAO.MissingBcPaymentProviderException.class).hasMessage("Provider must have ohip no!");
        assertThatThrownBy(() -> new MSPReconcile(true).getPayments("BC54", "81234", "missing", "", "", false, false, true, false))
                .isInstanceOf(BillingmasterDAO.MissingBcPaymentProviderException.class).hasMessage("Provider must have ohip no!").hasNoCause();
        assertThat(dao.findBcPayments("other", "81234", "BC54", "", "", false, false, true, false)).isEmpty();
    }

    @Test
    void shouldKeepNativeMoneyAndNullableFields_forRemittance() {
        remittance("001001", "20261016");
        assertThat(dao.findBcRemittance("812%", "95546")).singleElement().satisfies(row -> {
            assertThat(row.demographic_no()).isEqualTo(985546);
            assertThat(row.t_servicedate()).isEqualTo("20261015");
            assertThat(row.t_exp1()).isNull();
        });
        assertThat(dao.findBcRemittance("other", "95546")).isEmpty();
    }

    @Test
    void shouldReadWcbFeesAndNullableFields_throughTheExistingMapping() {
        jdbc.update("insert into wcb (billing_no, bill_amount, w_feeitem, w_icd9) values (?, ?, ?, ?)",
                BILL, "45.67", "00100", "250");
        assertThat(dao.findBcWcb(String.valueOf(BILL)))
                .isEqualTo(new BcBillingRows.WcbRow("45.67", "00100", "250"));
        assertThat(dao.findBcWcb("0")).isNull();
    }

    @Test
    void shouldRefuseToMarkAnAlreadyBilledClaim_whenPublishingTwice() {
        dao.markBcMasterBilled(MASTER);
        dao.markBcBillBilled(BILL);
        assertThatThrownBy(() -> dao.markBcMasterBilled(MASTER))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Claim changed");
    }

    @Test
    void shouldListInstalledBodyParts_whenSearchIsEmpty() {
        jdbc.update("INSERT INTO wcb_bp_code (code,level1,usagenote) VALUES (?,?,?)", "TST54", "Synthetic reference", "Synthetic UTF-8 note: café");
        var rows = bodyParts.findByCodeOrAnyLevel("%%");
        assertThat(rows).isNotEmpty();
        assertThat(rows).filteredOn(row -> "TST54".equals(row.getCode()))
                .singleElement().satisfies(row -> assertThat(row.getUsagenote()).isEqualTo("Synthetic UTF-8 note: café"));
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.getCode()).isNotBlank();
            row.getUsagenote();
        });
    }

    @Test
    void shouldReadOnlyReportPhoneFields_forSelectedPatients() {
        jdbc.update("UPDATE demographic SET phone=?,phone2=? WHERE demographic_no=?", "0012345", "0098765", 985546);
        assertThat(dao.findReportPhones(java.util.Arrays.asList("985546", "985546", "999999", null, "", "bad", "999999999999999999999")))
                .containsEntry("985546", new BillingmasterDAO.PatientPhones("0012345", "0098765"))
                .doesNotContainKey("999999");
    }

    @Test
    void shouldFailWithoutRecordingPayment_whenValidatedLineIsRemoved() {
        jdbc.update("UPDATE billing SET billingtype='Pri' WHERE billing_no=?", BILL);
        String line = String.valueOf(MASTER);
        assertThat(dao.findCurrentBillState(line)).isNotNull();
        jdbc.update("DELETE FROM billingmaster WHERE billingmaster_no=?", MASTER);
        BillingHistoryDAO archive = new BillingHistoryDAO();

        assertThatThrownBy(() -> archive.createBillingHistoryArchive(line, 12.50, "3"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM billing_history WHERE billingmaster_no=?", Integer.class, MASTER))
                .isZero();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"123456.78", "-12345.67", "badvalue9", " ", "12.34 "})
    void shouldArchiveEntireSourceAmount_withoutNumericCoercion(String source) {
        jdbc.update("UPDATE billing SET billingtype='Pri' WHERE billing_no=?", BILL);
        jdbc.update("UPDATE billingmaster SET bill_amount=?,paymentMethod='1' WHERE billingmaster_no=?", source, MASTER);
        new BillingHistoryDAO().createBillingHistoryArchive(String.valueOf(MASTER));
        assertThat(jdbc.queryForObject("SELECT amount FROM billing_history WHERE billingmaster_no=?", String.class, MASTER))
                .isEqualTo(source == null ? "" : source);
    }

    @Test
    void shouldPreserveAllCodeCharacters_whenBodyPartSearchIsWrapped() {
        jdbc.update("INSERT INTO wcb_bp_code (code,level1) VALUES ('TST54','Synthetic'),('TST55','Synthetic')");
        assertThat(bodyParts.findByCodeOrAnyLevel("%TST54%"))
                .extracting(io.github.carlos_emr.carlos.billing.CA.BC.model.WcbBpCode::getCode)
                .containsExactly("TST54");
    }

    @Test
    void shouldTreatLegacyWcbZeroDatesAsMissing_withoutRewritingThemOnAnUnrelatedEdit() {
        jdbc.update("INSERT INTO wcb (id,billing_no,demographic_no,provider_no) VALUES (95546,?,?,?)", BILL, 985546, "BC54");
        // Invoke the query implementation within this test's transaction so the owned uncommitted fixture is visible.
        BillingmasterDAO reader = org.springframework.test.util.AopTestUtils.getTargetObject(dao);
        var form = reader.getWCBForm("95546");
        assertThat(form.getFormCreated()).isNull();
        assertThat(form.getFormEdited()).isNull();
        assertThat(form.getW_dob()).isNull();
        assertThat(form.getW_doi()).isNull();
        assertThat(form.getW_servicedate()).isNull();
        assertThat(reader.getWCBForms(985546)).hasSize(1);
        assertThat(reader.findBcWcb(String.valueOf(BILL))).isNotNull();
        form.setW_problem("Synthetic unrelated edit");
        entityManager.merge(form);
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT CAST(w_doi AS CHAR) FROM wcb WHERE id=95546", String.class)).isEqualTo("0000-00-00");
        assertThat(jdbc.queryForObject("SELECT CAST(formCreated AS CHAR) FROM wcb WHERE id=95546", String.class)).isEqualTo("0000-00-00 00:00:00");
    }

    @Test
    void shouldRetainPrivatePayments_whenLegacyCreationDateIsZero() {
        jdbc.update("UPDATE billing SET billingtype='Pri' WHERE billing_no=?", BILL);
        jdbc.update("INSERT INTO billing_history (billingmaster_no,billingstatus,amount_received,payment_type_id) VALUES (?,'P','12.34',1)", MASTER);
        var rows = dao.findBcPrivatePayments("BC54", "81234", "BC54", "", "");
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().creationDate()).isNull();
    }


    @Test
    void shouldKeepAllHistoryTotalsConsistent_whenAmountsRequireExactSummationOrAreCorrupt() {
        for (String amount : java.util.List.of("0.10", "0.20", "")) {
            jdbc.update("INSERT INTO billing_history (billingmaster_no,amount_received,payment_type_id) VALUES (?,?,1)", MASTER, amount);
        }
        assertThat(historyDao.getTotalPaidFromHistory(MASTER, false)).isEqualTo(0.30);
        assertThat(historyDao.getTotalPaidFromHistoryByBillingMasterNos(java.util.List.of(MASTER))).containsEntry(MASTER, 0.30);
        assertThat(historyDao.getPaymentTotalsByBillingMasterNos(java.util.List.of(MASTER)).get(MASTER).excludingAdjustments()).isEqualTo(0.30);
        for (String corrupt : java.util.List.of("bad", "1e3", "1E9999999", "1e-999999")) {
            jdbc.update("INSERT INTO billing_history (billingmaster_no,amount_received,payment_type_id) VALUES (?,?,'10')", MASTER, corrupt);
            assertThat(historyDao.getTotalPaidFromHistory(MASTER, false)).isNaN();
            assertThat(historyDao.getTotalPaidFromHistoryByBillingMasterNos(java.util.List.of(MASTER)).get(MASTER)).isNaN();
            var totals = historyDao.getPaymentTotalsByBillingMasterNos(java.util.List.of(MASTER)).get(MASTER);
            assertThat(totals.includingAdjustments()).isNaN();
            assertThat(totals.excludingAdjustments()).isEqualTo(0.30);
            jdbc.update("DELETE FROM billing_history WHERE billingmaster_no=? AND amount_received=?", MASTER, corrupt);
        }
    }

}
