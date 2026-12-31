/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import io.github.carlos_emr.carlos.billings.ca.bc.service.BcPrivatePaymentService.Outcome;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * BC Receive Payment against a real database, with real commits: the payment history row and the
 * paid private status commit together, a part payment leaves the line owing, a deleted bill or one
 * that is no longer private gets nothing, and the bill's locks are held until the commit, so an
 * unbill waits for the payment, or the payment waits for the unbill and then sees the deleted
 * status.
 *
 * @since 2026-12-19
 */
@Tag("integration")
@Tag("billing")
@DisplayName("BC private payment service (database)")
@ContextConfiguration(inheritLocations = false, locations = "classpath:test-bc-billing-context.xml")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BcPrivatePaymentServiceIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "999998";
    private static final Runnable BEFORE_WRITING = () -> { };
    /** CASH, as Receive Payment offers it. */
    private static final String CASH = "1";

    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private DataSource dataSource;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    private BcPrivatePaymentService service;
    /** Reads outside any transaction, so on a connection of its own: it sees committed rows only. */
    private JdbcTemplate observer;
    private final List<Integer> invoices = new ArrayList<>();
    private final List<Integer> lines = new ArrayList<>();

    @BeforeEach
    void createService() {
        // Built by Spring, so the @Transactional proxy and the qualified DAO are the real ones.
        service = applicationContext.getAutowireCapableBeanFactory().createBean(BcPrivatePaymentService.class);
        observer = new JdbcTemplate(dataSource);
    }

    @AfterEach
    void removeCommittedFixtures() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            for (Integer line : lines) {
                entityManager.createQuery("delete from BillingHistory h where h.billingMasterNo = :id")
                        .setParameter("id", line).executeUpdate();
                entityManager.createQuery("delete from Billingmaster b where b.billingmasterNo = :id")
                        .setParameter("id", line).executeUpdate();
            }
            for (Integer invoice : invoices) {
                entityManager.createQuery("delete from Billing b where b.id = :id")
                        .setParameter("id", invoice).executeUpdate();
            }
        });
    }

    @Test
    void shouldCommitTheHistoryAndThePaidStatusTogether_whenThePaymentCoversTheLine() {
        int invoice = invoice("O");
        int line = line(invoice, "O");

        assertThat(service.receive(invoice, line, 25.50, CASH, BEFORE_WRITING)).isEqualTo(Outcome.RECORDED);

        assertThat(committedLineStatus(line)).isEqualTo("A");
        assertThat(committedPayments(line)).containsExactly("25.5");
    }

    @Test
    void shouldLeaveTheLineOwing_whenThePaymentIsPartial() {
        int invoice = invoice("O");
        int line = line(invoice, "O");

        assertThat(service.receive(invoice, line, 10.00, CASH, BEFORE_WRITING)).isEqualTo(Outcome.RECORDED);
        assertThat(committedLineStatus(line)).isEqualTo("O");

        // The second instalment pays the rest.
        assertThat(service.receive(invoice, line, 15.50, CASH, BEFORE_WRITING)).isEqualTo(Outcome.RECORDED);
        assertThat(committedLineStatus(line)).isEqualTo("A");
        assertThat(committedPayments(line)).containsExactlyInAnyOrder("10.0", "15.5");
    }

    @Test
    void shouldMakeThePaidLineOwedAgain_whenARefundLeavesMoneyOwing() {
        int invoice = invoice("P");
        int line = line(invoice, "P");
        assertThat(service.receive(invoice, line, 25.50, CASH, BEFORE_WRITING)).isEqualTo(Outcome.RECORDED);
        assertThat(committedLineStatus(line)).isEqualTo("A");

        // Ten of the 25.50 paid goes back to the patient: ten is owed on the line again.
        assertThat(service.receive(invoice, line, -10.00, CASH, BEFORE_WRITING)).isEqualTo(Outcome.RECORDED);

        assertThat(committedLineStatus(line)).isEqualTo("P");
        assertThat(committedPayments(line)).containsExactlyInAnyOrder("25.5", "-10.0");
    }

    @Test
    void shouldKeepTheLinePaid_whenARefundLeavesNothingOwing() {
        int invoice = invoice("P");
        int line = line(invoice, "P");
        assertThat(service.receive(invoice, line, 30.00, CASH, BEFORE_WRITING)).isEqualTo(Outcome.RECORDED);

        // The 4.50 paid over the bill goes back: the line is still paid in full.
        assertThat(service.receive(invoice, line, -4.50, CASH, BEFORE_WRITING)).isEqualTo(Outcome.RECORDED);

        assertThat(committedLineStatus(line)).isEqualTo("A");
        assertThat(committedPayments(line)).containsExactlyInAnyOrder("30.0", "-4.5");
    }

    @Test
    void shouldLeaveAnOwingLineAsItWas_whenARefundIsRecorded() {
        int invoice = invoice("O");
        int line = line(invoice, "O");
        assertThat(service.receive(invoice, line, 10.00, CASH, BEFORE_WRITING)).isEqualTo(Outcome.RECORDED);

        // A line never settled keeps its status: only a line marked paid is made owed again.
        assertThat(service.receive(invoice, line, -10.00, CASH, BEFORE_WRITING)).isEqualTo(Outcome.RECORDED);

        assertThat(committedLineStatus(line)).isEqualTo("O");
    }

    @ParameterizedTest(name = "invoice {0}, line {1}")
    @CsvSource({"D,D", "O,D", "D,O"})
    void shouldWriteNothing_whenTheBillWasDeleted(String invoiceStatus, String lineStatus) {
        int invoice = invoice(invoiceStatus);
        int line = line(invoice, lineStatus);

        assertThat(service.receive(invoice, line, 25.50, CASH, Assertions::fail)).isEqualTo(Outcome.BILL_DELETED);

        assertThat(committedLineStatus(line)).isEqualTo(lineStatus);
        assertThat(committedPayments(line)).isEmpty();
    }

    @Test
    void shouldWriteNothing_whenTheBillIsNoLongerPrivate() {
        // An Adjust Bill save made it an MSP claim after the Receive Payment window was opened.
        int invoice = invoice("O", "MSP");
        int line = line(invoice, "O");

        assertThat(service.receive(invoice, line, 25.50, CASH, Assertions::fail)).isEqualTo(Outcome.NOT_PRIVATE);

        assertThat(committedLineStatus(line)).isEqualTo("O");
        assertThat(committedPayments(line)).isEmpty();
    }

    @Test
    void shouldRecordNothing_whenAnUnbillCommitsWhileThePaymentWaitsForTheBill() throws Exception {
        int invoice = invoice("O");
        int line = line(invoice, "O");
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try (Connection unbill = dataSource.getConnection()) {
            unbill.setAutoCommit(false);
            // The unbill holds the invoice and its line, as BcClaimUnbillService does, and deletes both.
            execute(unbill, "update billing set status='D' where billing_no=?", invoice);
            execute(unbill, "update billingmaster set billingstatus='D' where billingmaster_no=?", line);

            Future<Outcome> payment = worker.submit(() -> service.receive(invoice, line, 25.50, CASH, BEFORE_WRITING));
            LockWaitObserver.awaitBlockedBy(unbill, payment, "The payment did not wait for the unbill's locks");
            unbill.commit();

            assertThat(payment.get(10, TimeUnit.SECONDS)).isEqualTo(Outcome.BILL_DELETED);
        } finally {
            worker.shutdownNow();
        }
        assertThat(committedLineStatus(line)).isEqualTo("D");
        assertThat(committedPayments(line)).isEmpty();
    }

    @Test
    void shouldWriteNothing_whenTheLineIsOnAnotherInvoice() {
        int invoice = invoice("O");
        int other = invoice("O");
        int line = line(other, "O");

        assertThat(service.receive(invoice, line, 25.50, CASH, Assertions::fail)).isEqualTo(Outcome.LINE_OF_ANOTHER_BILL);
        assertThat(service.receive(invoice, Integer.MAX_VALUE, 25.50, CASH, Assertions::fail)).isEqualTo(Outcome.NOT_FOUND);
        assertThat(service.receive(Integer.MAX_VALUE, line, 25.50, CASH, Assertions::fail)).isEqualTo(Outcome.LINE_OF_ANOTHER_BILL);

        assertThat(committedLineStatus(line)).isEqualTo("O");
        assertThat(committedPayments(line)).isEmpty();
    }

    @Test
    void shouldHoldTheInvoiceAndLineLocks_untilThePaymentCommits() {
        int invoice = invoice("O");
        int line = line(invoice, "O");

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            assertThat(service.receive(invoice, line, 25.50, CASH, BEFORE_WRITING)).isEqualTo(Outcome.RECORDED);
            // An unbill, an Adjust Bill save or a remittance on another connection waits for this.
            assertThat(otherConnectionCanLock("billing", "billing_no", invoice)).isFalse();
            assertThat(otherConnectionCanLock("billingmaster", "billingmaster_no", line)).isFalse();
        });

        assertThat(otherConnectionCanLock("billing", "billing_no", invoice)).isTrue();
        assertThat(otherConnectionCanLock("billingmaster", "billingmaster_no", line)).isTrue();
        assertThat(committedLineStatus(line)).isEqualTo("A");
    }

    @Test
    void shouldStoreNothing_whenTheCommitFails() {
        int invoice = invoice("O");
        int line = line(invoice, "O");
        Runnable failingCommit = () -> TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                throw new IllegalStateException("FAKE failure of the commit");
            }
        });

        assertThatThrownBy(() -> service.receive(invoice, line, 25.50, CASH, failingCommit))
                .hasMessage("FAKE failure of the commit");

        assertThat(committedLineStatus(line)).isEqualTo("O");
        assertThat(committedPayments(line)).isEmpty();
    }

    @Test
    void shouldOfferNoElectronicPayment_whichOnlyARemittanceMakes() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            for (String name : List.of("FAKE CASH", "ELECTRONIC", "ELECTRONIC", "FAKE CHEQUE")) {
                BillingPaymentType type = new BillingPaymentType();
                type.setPaymentType(name);
                entityManager.persist(type);
            }
            entityManager.flush();

            assertThat(service.paymentMethods()).extracting(BillingPaymentType::getPaymentType)
                    .contains("FAKE CASH", "FAKE CHEQUE").doesNotContain("ELECTRONIC");
            status.setRollbackOnly();
        });
    }

    @Test
    void shouldRollBackTheHistory_whenTheCallersTransactionRollsBack() {
        int invoice = invoice("O");
        int line = line(invoice, "O");

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            assertThat(service.receive(invoice, line, 25.50, CASH, BEFORE_WRITING)).isEqualTo(Outcome.RECORDED);
            status.setRollbackOnly();
        });

        // One unit: neither the history row nor the settled status survives.
        assertThat(committedLineStatus(line)).isEqualTo("O");
        assertThat(committedPayments(line)).isEmpty();
    }

    private int invoice(String status) {
        return invoice(status, "Pri");
    }

    private int invoice(String status, String type) {
        return new TransactionTemplate(transactionManager).execute(tx -> {
            Billing bill = new Billing();
            bill.setStatus(status);
            bill.setProviderNo(PROVIDER);
            bill.setBillingtype(type);
            bill.setAppointmentNo(0);
            entityManager.persist(bill);
            invoices.add(bill.getId());
            return bill.getId();
        });
    }

    private int line(int invoice, String status) {
        return new TransactionTemplate(transactionManager).execute(tx -> {
            Billingmaster master = new Billingmaster();
            master.setBillingNo(invoice);
            master.setBillingstatus(status);
            master.setBillAmount("25.50");
            master.setPractitionerNo("FAKE01");
            entityManager.persist(master);
            lines.add(master.getBillingmasterNo());
            return master.getBillingmasterNo();
        });
    }

    private String committedLineStatus(int line) {
        return observer.queryForObject("select billingstatus from billingmaster where billingmaster_no=?",
                String.class, line);
    }

    private List<String> committedPayments(int line) {
        return observer.queryForList("select amount_received from billing_history where billingmaster_no=?",
                String.class, line);
    }

    private static void execute(Connection connection, String sql, int id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            assertThat(statement.executeUpdate()).isOne();
        }
    }

    private boolean otherConnectionCanLock(String table, String key, int id) {
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(
                     "select " + key + " from " + table + " where " + key + "=? for update skip locked")) {
            connection.setAutoCommit(false);
            statement.setInt(1, id);
            try (var rows = statement.executeQuery()) {
                return rows.next();
            } finally {
                connection.rollback();
            }
        } catch (java.sql.SQLException failure) {
            throw new AssertionError(failure);
        }
    }
}
