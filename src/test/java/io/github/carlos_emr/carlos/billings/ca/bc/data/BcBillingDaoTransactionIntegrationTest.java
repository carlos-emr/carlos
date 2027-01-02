/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.LogTeleplanTxDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.LogTeleplanTx;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS00;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPBillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingReProcessBill2Action;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import javax.sql.DataSource;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.util.ReflectionTestUtils;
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
    void shouldVersionClaimAndReportIndependently_whenTheLinkedFormStaysTheSame() {
        var tx = new TransactionTemplate(transactionManager);
        var jdbc = new JdbcTemplate(dataSource);
        var missing = tx.execute(status -> masters.lockWcbCorrection(masterId));
        assertThat(missing).isNull();
        jdbc.update("insert into wcb (billing_no, demographic_no, provider_no, status, w_feeitem, formCreated, formEdited, "
                + "w_dob, w_servicedate, w_doi) values (?, 985560, '0', 'O', '19937', '2026-11-01 09:00:00', "
                + "'2026-11-01 09:00:00', '2000-01-01', '2026-11-01', '2026-11-01')", billId);
        var opened = tx.execute(status -> masters.lockWcbCorrection(masterId));

        jdbc.update("update wcb set w_diagnosis='FAKE diagnosis A' where billing_no=?", billId);
        var revised = tx.execute(status -> masters.lockWcbCorrection(masterId));
        assertThat(revised.formId()).isEqualTo(opened.formId());
        assertThat(revised.version()).isNotEqualTo(opened.version());

        jdbc.update("update billingmaster set dx_code1='724' where billingmaster_no=?", masterId);
        var adjusted = tx.execute(status -> masters.lockWcbCorrection(masterId));
        assertThat(adjusted.formId()).isEqualTo(opened.formId());
        assertThat(adjusted.version()).isNotEqualTo(revised.version());

        jdbc.update("update wcb set w_city='Victoria' where billing_no=?", billId);
        var moved = tx.execute(status -> masters.lockWcbCorrection(masterId));
        assertThat(moved.version()).isNotEqualTo(adjusted.version());

        jdbc.update("update billing set provider_no='BC55' where billing_no=?", billId);
        var reassigned = tx.execute(status -> masters.lockWcbCorrection(masterId));
        assertThat(reassigned.version()).isNotEqualTo(moved.version());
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
        String line = Integer.toString(masterId);
        var request = new MockHttpServletRequest("GET", "/billing/CA/BC/reprocessBill");
        request.addParameter("billingmaster_no", line);
        request.getSession().setAttribute("user", "BC54");
        var user = Mockito.mock(LoggedInInfo.class);
        var access = Mockito.mock(SecurityInfoManager.class);
        Mockito.when(access.hasPrivilege(user, "_billing", "w", null)).thenReturn(true);
        Mockito.when(access.hasPrivilege(user, "_billing", "w", "985560")).thenReturn(true);
        Mockito.when(access.isAllowedAccessToPatientRecord(user, 985560)).thenReturn(true);
        var properties = CarlosProperties.getInstance();
        Object previous = properties.setProperty("billregion", "BC");
        try (var context = Mockito.mockStatic(ServletActionContext.class);
             var session = Mockito.mockStatic(LoggedInInfo.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
            session.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(user);
            var action = new BillingReProcessBill2Action();
            ReflectionTestUtils.setField(action, "securityInfoManager", access);
            assertThat(action.execute()).isEqualTo("success");
        } finally {
            if (previous == null) properties.remove("billregion");
            else properties.put("billregion", previous);
        }
        assertThat(request.getAttribute("billingmaster_no")).isEqualTo(line);
    }

    @Test
    void shouldRollBackClaimAndHistory_whenTheNextSelectedClaimIsMissing() throws Exception {
        var jdbc = new JdbcTemplate(dataSource);
        jdbc.update("update billing set billingtype='MSP' where billing_no=?", billId);
        jdbc.update("update billingmaster set bill_amount='12.50', clarification_code='00', service_date='20261015' "
                + "where billingmaster_no=?", masterId);
        var request = new MockHttpServletRequest("POST", "/billing/CA/BC/reprocessBill");
        var response = new MockHttpServletResponse();
        request.addParameter("billCheck", billId + "_" + masterId, "999999999_999999999");
        request.addParameter("submitOperation", "Settle Bill");
        request.getSession().setAttribute("user", "BC54");
        var user = Mockito.mock(LoggedInInfo.class);
        var access = Mockito.mock(SecurityInfoManager.class);
        Mockito.when(access.hasPrivilege(user, "_billing", "w", null)).thenReturn(true);
        Mockito.when(access.hasPrivilege(user, "_billing", "w", "985560")).thenReturn(true);
        Mockito.when(access.isAllowedAccessToPatientRecord(user, 985560)).thenReturn(true);
        var demo = new Demographic();
        demo.setFirstName("FAKE");
        demo.setLastName("TEST");
        demo.setHcType("BC");
        demo.setYearOfBirth("2000");
        demo.setMonthOfBirth("01");
        demo.setDateOfBirth("01");
        var properties = CarlosProperties.getInstance();
        Object previous = properties.setProperty("billregion", "BC");
        try (var context = Mockito.mockStatic(ServletActionContext.class);
             var session = Mockito.mockStatic(LoggedInInfo.class);
             var patients = Mockito.mockConstruction(DemographicData.class, (data, ignored) ->
                     Mockito.when(data.getDemographic(Mockito.eq(user), Mockito.anyString())).thenReturn(demo))) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(response);
            session.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(user);
            var action = new BillingReProcessBill2Action();
            ReflectionTestUtils.setField(action, "securityInfoManager", access);
            action.execute();
            assertThat(patients.constructed()).hasSize(1);
            assertThat(response.getStatus()).isEqualTo(404);
        } finally {
            if (previous == null) properties.remove("billregion");
            else properties.put("billregion", previous);
        }
        assertThat(committedMasterStatus()).isEqualTo("O");
        assertThat(jdbc.queryForList("select billingstatus from billing_history where billingmaster_no=?", String.class, masterId))
                .isEmpty();
    }

    @Test
    void shouldRollBackReprocessingAndHistory_whenTheLastWriteFails() {
        var jdbc = new JdbcTemplate(dataSource);
        String line = Integer.toString(masterId);
        String history = "select billingstatus from billing_history where billingmaster_no=?";
        jdbc.update("update billing set billingtype='MSP' where billing_no=?", billId);
        // The action gives a claim the type WCB only when it has a form with its service code and a BC health number.
        // The BC table requires these dates.
        jdbc.update("insert into wcb (billing_no, demographic_no, provider_no, status, w_feeitem, formCreated, formEdited, "
                + "w_dob, w_servicedate, w_doi) values (?, 985560, '0', 'O', '19937', '2026-11-01 09:00:00', '2026-11-01 09:00:00', "
                + "'2000-01-01', '2026-11-01', '2026-11-01')", billId);
        var request = new MockHttpServletRequest("POST", "/billing/CA/BC/reprocessBill");
        request.addParameter("billingmasterNo", line);
        request.addParameter("correctionVersion", io.github.carlos_emr.carlos.billings.ca.service.LegacyBillingCorrectionVersion
                .bcAdjustment(masters.getBilling(billId), masters.getBillingmaster(masterId), "", ""));
        request.getSession().setAttribute("user", "BC54");
        var user = Mockito.mock(LoggedInInfo.class);
        var access = Mockito.mock(SecurityInfoManager.class);
        Mockito.when(access.hasPrivilege(user, "_billing", "w", null)).thenReturn(true);
        Mockito.when(access.hasPrivilege(user, "_billing", "w", "985560")).thenReturn(true);
        Mockito.when(access.isAllowedAccessToPatientRecord(user, 985560)).thenReturn(true);
        var demo = new Demographic();
        demo.setFirstName("FAKE");
        demo.setLastName("TEST");
        demo.setHcType("BC");
        demo.setHin("9012372173");
        demo.setYearOfBirth("2000");
        demo.setMonthOfBirth("01");
        demo.setDateOfBirth("01");
        var properties = CarlosProperties.getInstance();
        Object previous = properties.setProperty("billregion", "BC");
        try (var context = Mockito.mockStatic(ServletActionContext.class);
             var session = Mockito.mockStatic(LoggedInInfo.class);
             var _ = Mockito.mockConstruction(DemographicData.class, (data, ignored) ->
                     Mockito.when(data.getDemographic(Mockito.eq(user), Mockito.anyString())).thenReturn(demo));
             var _ = Mockito.mockConstruction(MSPBillingNote.class, (note, ignored) ->
                     Mockito.doAnswer(call -> {
                         entityManager.flush();
                         assertThat(otherConnectionCanLockClaim()).isFalse();
                         assertThat(jdbc.queryForList(history, String.class, masterId)).containsExactly("W");
                         assertThat(jdbc.queryForObject("select billingtype from billing where billing_no=?",
                                 String.class, billId)).isEqualTo("WCB");
                         throw new IllegalStateException("synthetic note failure");
                     }).when(note).addNote(Mockito.eq(line), Mockito.any(), Mockito.any()))) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
            session.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(user);
            var action = new BillingReProcessBill2Action();
            ReflectionTestUtils.setField(action, "securityInfoManager", access);
            action.setBillingmasterNo(line);
            action.setLocationVisit("00");
            action.setServiceDate("2026-10-15");
            action.setStatus("W");
            action.setService_code("19937");
            action.setSubmissionCode("C");
            action.setCorrespondenceCode("N");
            action.setBillingAmount("12.50");
            assertThatThrownBy(action::execute).isInstanceOf(IllegalStateException.class)
                    .hasMessage("synthetic note failure");
        } finally {
            if (previous == null) properties.remove("billregion");
            else properties.put("billregion", previous);
        }
        assertThat(committedMasterStatus()).isEqualTo("O");
        assertThat(jdbc.queryForObject("select billingtype from billing where billing_no=?", String.class, billId))
                .isEqualTo("MSP");
        assertThat(jdbc.queryForList(history, String.class, masterId)).isEmpty();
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
