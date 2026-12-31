/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.LogTeleplanTxDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.LogTeleplanTx;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS00;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPBillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.AdjustBillPages;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.AdjustBillViewModel;
import io.github.carlos_emr.carlos.billings.ca.service.LegacyBillingCorrectionVersion;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Real commit/rollback checks, including a failure after generated log and status writes. */
@Tag("integration")
@Tag("dao")
@ContextConfiguration(inheritLocations = false, locations = "classpath:test-bc-billing-context.xml")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BcBillingDaoTransactionIntegrationTest extends CarlosTestBase {
    private static final String ADJUST_BILL = "/billing/CA/BC/reprocessBill";

    @Autowired @Qualifier("billingmasterDAO") private BillingmasterDAO masters;
    @Autowired private LogTeleplanTxDao logDao;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private DataSource dataSource;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;
    private int billId;
    private int masterId;
    private Integer logId;

    @BeforeEach
    void persistOpenBill() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            Billing bill = new Billing();
            bill.setStatus("O");
            bill.setDemographicNo(985560);
            bill.setProviderNo("BC54");
            entityManager.persist(bill);
            billId = bill.getId();
            Billingmaster master = new Billingmaster();
            master.setBillingNo(billId);
            master.setDemographicNo(985560);
            master.setBillingstatus("O");
            entityManager.persist(master);
            masterId = master.getBillingmasterNo();
        });
    }

    @AfterEach
    void removeCommittedFixtures() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            if (logId != null) entityManager.createQuery("delete from LogTeleplanTx l where l.id = :id")
                    .setParameter("id", logId).executeUpdate();
            entityManager.createQuery("delete from Billingmaster b where b.billingmasterNo = :id")
                    .setParameter("id", masterId).executeUpdate();
            entityManager.createNativeQuery("delete from wcb where billing_no = :id")
                    .setParameter("id", billId).executeUpdate();
            entityManager.createQuery("delete from Billing b where b.id = :id")
                    .setParameter("id", billId).executeUpdate();
        });
    }

    private void record(boolean fail) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            LogTeleplanTx log = new LogTeleplanTx();
            log.setClaim(new byte[]{1, 2, 3});
            logDao.persist(log);
            logId = log.getId();
            masters.markBcBillBilled(billId);
            masters.markBcMasterBilled(masterId);
            entityManager.flush();
            // A separate physical connection must still see the earlier committed status.
            assertThat(committedMasterStatus()).isEqualTo("O");
            if (fail) throw new IllegalStateException("synthetic failure after earlier writes");
        });
    }

    @Test
    void shouldLoadClaimComment_forTheTeleplanWriter() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                entityManager.createQuery("update Billingmaster b set b.claimComment = :comment, b.correspondenceCode = '0', "
                        + "b.demographicNo = 985560, b.dxCode1 = '250', b.serviceDate = '20261101' "
                        + "where b.billingmasterNo = :id").setParameter("comment", "FAKE CLAIM COMMENT").setParameter("id", masterId)
                        .executeUpdate());
        assertThat(masters.getBillingMasterByBillingNo(String.valueOf(billId))).singleElement().satisfies(row -> {
            assertThat(row.getBillingmasterNo()).isEqualTo(masterId);
            assertThat(row.getCorrespondenceCode()).isEqualTo("0");
            assertThat(row.getClaimComment()).isEqualTo("FAKE CLAIM COMMENT");
            assertThat(row.getDxCode1()).isEqualTo("250");
        });
        assertThat(masters.findRecentDiagnosisRows("985560")).anySatisfy(diagnosis -> {
            assertThat(diagnosis.firstCode()).isEqualTo("250");
            assertThat(diagnosis.serviceDate()).isEqualTo("20261101");
        });
    }

    @Test
    void shouldFindTheInvoiceOfAClaim_withoutATransactionOfTheCaller() {
        assertThat(masters.invoiceNumberForClaim(masterId)).isEqualTo(billId);
    }

    @Test
    void shouldFindTheInvoiceOfAClaim_thatTheCallerHasNotCommitted() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            Billingmaster added = new Billingmaster();
            added.setBillingNo(billId);
            added.setDemographicNo(985560);
            added.setBillingstatus("O");
            entityManager.persist(added);
            entityManager.flush();
            int claim = added.getBillingmasterNo();
            // This read has a transaction of its own and does not see the new claim.
            assertThat(masters.getBillingmaster(claim)).isNull();
            assertThat(masters.invoiceNumberForClaim(claim)).isEqualTo(billId);
            status.setRollbackOnly();
        });
    }

    @Test
    void shouldFindNoInvoice_forAnUnknownClaim() {
        assertThat(masters.invoiceNumberForClaim(999999999)).isNull();
    }

    @Test
    void shouldOpenTheBill_forAnAdjustment() throws Exception {
        try (var _ = new ClinicSettings().set("billregion", "BC");
             var pages = AdjustBillPages.with(rights(), Mockito.mock(DemographicManager.class), transactionManager)) {
            var request = pages.signedIn("GET", ADJUST_BILL);
            request.setParameter("billingmaster_no", Integer.toString(masterId));

            assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/adjustBill.jsp");

            var page = (AdjustBillViewModel) request.getAttribute("adjust");
            assertThat(page.claim().getBillingmasterNo()).isEqualTo(masterId);
            assertThat(page.invoice().getId()).isEqualTo(billId);
        }
        assertThat(otherConnectionCanLockClaim()).isTrue();
    }

    @Test
    void shouldRollBackClaimAndHistory_whenTheNextSelectedClaimIsMissing() throws Exception {
        var jdbc = new JdbcTemplate(dataSource);
        jdbc.update("update billing set billingtype='MSP' where billing_no=?", billId);
        jdbc.update("update billingmaster set bill_amount='12.50', clarification_code='00', service_date='20261015' "
                + "where billingmaster_no=?", masterId);
        var patients = patients(null);
        try (var _ = new ClinicSettings().set("billregion", "BC");
             var pages = AdjustBillPages.with(rights(), patients, transactionManager)) {
            var request = pages.signedIn("POST", ADJUST_BILL + "SettleSelected");
            request.addParameter("billCheck", billId + "_" + masterId, "999999999_999999999");

            assertThat(pages.send(request).getStatus()).isEqualTo(404);
        }
        // The first claim was changed before the second one was missed.
        Mockito.verify(patients).getDemographic(Mockito.any(), Mockito.eq("985560"));
        assertThat(committedMasterStatus()).isEqualTo("O");
        assertThat(jdbc.queryForList("select billingstatus from billing_history where billingmaster_no=?", String.class, masterId))
                .isEmpty();
    }

    @Test
    void shouldRollBackReprocessingAndHistory_whenTheLastWriteFails() throws Exception {
        var jdbc = new JdbcTemplate(dataSource);
        String line = Integer.toString(masterId);
        String history = "select billingstatus from billing_history where billingmaster_no=?";
        jdbc.update("update billing set billingtype='MSP' where billing_no=?", billId);
        // A claim becomes a WorkSafeBC one only when it has a form with its service code and a BC health number.
        // The BC table requires these dates.
        jdbc.update("insert into wcb (billing_no, demographic_no, provider_no, status, w_feeitem, formCreated, formEdited, "
                + "w_dob, w_servicedate, w_doi) values (?, 985560, '0', 'O', '19937', '2026-11-01 09:00:00', '2026-11-01 09:00:00', "
                + "'2000-01-01', '2026-11-01', '2026-11-01')", billId);
        var written = new AtomicBoolean();
        try (var _ = new ClinicSettings().set("billregion", "BC");
             var pages = AdjustBillPages.with(rights(), patients("9012372173"), transactionManager);
             var _ = Mockito.mockConstruction(MSPBillingNote.class, (note, ignored) ->
                     Mockito.doAnswer(call -> {
                         entityManager.flush();
                         assertThat(otherConnectionCanLockClaim()).isFalse();
                         assertThat(jdbc.queryForList(history, String.class, masterId)).containsExactly("W");
                         assertThat(jdbc.queryForObject("select billingtype from billing where billing_no=?",
                                 String.class, billId)).isEqualTo("WCB");
                         written.set(true);
                         throw new IllegalStateException("synthetic note failure");
                     }).when(note).addNote(Mockito.eq(line), Mockito.any(), Mockito.any()))) {
            var request = pages.signedIn("POST", ADJUST_BILL + "Save");
            request.addParameter("correctionVersion", LegacyBillingCorrectionVersion
                    .bcAdjustment(masters.getBilling(billId), masters.getBillingmaster(masterId), "", ""));
            Map.of("billingmasterNo", line, "locationVisit", "00", "serviceDate", "2026-10-15", "status", "W", "service_code", "19937",
                    "submissionCode", "C", "correspondenceCode", "N", "billingAmount", "12.50").forEach(request::addParameter);

            assertThat(pages.send(request).getStatus()).isEqualTo(500);
            assertThat(written).as("the note failed after all other writes").isTrue();
        }
        assertThat(committedMasterStatus()).isEqualTo("O");
        assertThat(jdbc.queryForObject("select billingtype from billing where billing_no=?", String.class, billId))
                .isEqualTo("MSP");
        assertThat(jdbc.queryForList(history, String.class, masterId)).isEmpty();
    }

    private static SecurityInfoManager rights() {
        var rights = Mockito.mock(SecurityInfoManager.class);
        Mockito.when(rights.hasPrivilege(Mockito.any(), Mockito.eq("_billing"), Mockito.eq("w"), Mockito.any())).thenReturn(true);
        Mockito.when(rights.isAllowedAccessToPatientRecord(Mockito.any(), Mockito.eq(985560))).thenReturn(true);
        return rights;
    }

    private static DemographicManager patients(String healthNumber) {
        var demo = new Demographic();
        demo.setFirstName("FAKE");
        demo.setLastName("TEST");
        demo.setHcType("BC");
        demo.setHin(healthNumber);
        demo.setYearOfBirth("2000");
        demo.setMonthOfBirth("01");
        demo.setDateOfBirth("01");
        var patients = Mockito.mock(DemographicManager.class);
        Mockito.when(patients.getDemographic(Mockito.any(), Mockito.eq("985560"))).thenReturn(demo);
        return patients;
    }

    @Test
    void shouldHoldClaimUntilTransactionEnds_whenArchivingALocalPayment() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        String history = "select seqNum from billing_history where billingmaster_no=?";
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            TeleplanS00 payment = new TeleplanS00();
            payment.setS21Id(95546);
            payment.setOfficeNo(String.format(java.util.Locale.ROOT, "%07d", masterId));
            payment.setS00Type("S01");
            payment.setDataSeq("0000102");
            entityManager.persist(payment);
            entityManager.flush();

            new BillingHistoryDAO().createBillingHistoryArchive(String.valueOf(masterId), 12.50, "3");
            entityManager.flush();
            assertThat(jdbc.queryForList(history, String.class, masterId)).containsExactly("0000102");
            assertThat(otherConnectionCanLockClaim()).isFalse();
            status.setRollbackOnly();
        });
        assertThat(otherConnectionCanLockClaim()).isTrue();
        assertThat(jdbc.queryForList(history, String.class, masterId)).isEmpty();
    }

    private boolean otherConnectionCanLockClaim() {
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(
                     "select billingmaster_no from billingmaster where billingmaster_no=? for update skip locked")) {
            connection.setAutoCommit(false);
            statement.setInt(1, masterId);
            try (var rows = statement.executeQuery()) {
                return rows.next();
            } finally {
                connection.rollback();
            }
        } catch (java.sql.SQLException failure) {
            throw new AssertionError(failure);
        }
    }

    @Test
    void shouldRequireAPublicationTransaction_beforeStatusWrites() {
        assertThatThrownBy(() -> masters.markBcMasterBilled(masterId))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
        assertThat(committedMasterStatus()).isEqualTo("O");
    }

    @Test
    void shouldCommitGeneratedLogAndBothStatuses_whenBatchCompletes() {
        record(false);
        assertCommittedState("B", 1);
    }

    @Test
    void shouldRollbackGeneratedLogAndBothStatuses_whenLaterWorkFails() {
        assertThatThrownBy(() -> record(true))
                .isInstanceOf(IllegalStateException.class).hasMessage("synthetic failure after earlier writes");
        assertCommittedState("O", 0);
    }

    @Test
    void shouldRetainLegacyRequiresNewReads_whenCallerHasUncommittedStatuses() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            masters.markBcMasterBilled(masterId);
            entityManager.flush();
            assertThat(entityManager.find(Billingmaster.class, masterId).getBillingstatus()).isEqualTo("B");
            // Legacy public entry points suspend this transaction and see the committed row.
            assertThat(masters.getBillingmaster(masterId).getBillingstatus()).isEqualTo("O");
            assertThat(masters.getBillingmaster(String.valueOf(masterId)).getBillingstatus()).isEqualTo("O");
            assertThat(masters.getBillingMasterByBillingMasterNo(String.valueOf(masterId)).getBillingstatus()).isEqualTo("O");
            assertThat(masters.getBillingmasterByBillingNo(billId)).extracting(Billingmaster::getBillingstatus)
                    .containsExactly("O");
            assertThat(masters.getBillingMasterByBillingNo(String.valueOf(billId)))
                    .extracting(Billingmaster::getBillingstatus).containsExactly("O");
            status.setRollbackOnly();
        });
        assertThat(committedMasterStatus()).isEqualTo("O");
    }

    private void assertCommittedState(String expected, int logs) {
        JdbcTemplate observer = new JdbcTemplate(dataSource);
        assertThat(observer.queryForObject("select status from billing where billing_no=?", String.class, billId))
                .isEqualTo(expected);
        assertThat(observer.queryForObject("select billingstatus from billingmaster where billingmaster_no=?", String.class, masterId))
                .isEqualTo(expected);
        assertThat(observer.queryForObject("select count(*) from log_teleplantx where log_no=?", Integer.class, logId))
                .isEqualTo(logs);
    }

    private String committedMasterStatus() {
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement("select billingstatus from billingmaster where billingmaster_no=?")) {
            statement.setInt(1, masterId);
            try (var rows = statement.executeQuery()) {
                assertThat(rows.next()).isTrue();
                return rows.getString(1);
            }
        } catch (java.sql.SQLException failure) {
            throw new AssertionError(failure);
        }
    }
}
