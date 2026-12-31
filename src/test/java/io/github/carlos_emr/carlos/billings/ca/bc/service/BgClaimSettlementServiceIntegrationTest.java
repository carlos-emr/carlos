/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import java.util.stream.Stream;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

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
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS00Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS00;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * "Settle Paid Claims" with real commits. Every claim is billed with 25.50.
 *
 * @since 2026-12-31
 */
@DisplayName("Settling the claims that MSP paid with another amount")
@Tag("integration")
@Tag("billing")
@ContextConfiguration(inheritLocations = false, locations = "classpath:test-bc-billing-context.xml")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BgClaimSettlementServiceIntegrationTest extends CarlosTestBase {

    private static final int NOBODY = 7654321;

    @Autowired private PlatformTransactionManager transactions;
    @Autowired private TeleplanS00Dao remittanceLines;
    @Autowired private DataSource dataSource;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    private BgClaimSettlementService service;
    /** Sees only what is committed. */
    private JdbcTemplate committed;
    private final List<Object> stored = new ArrayList<>();
    private final List<Integer> claims = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = applicationContext.getAutowireCapableBeanFactory().createBean(BgClaimSettlementService.class);
        committed = new JdbcTemplate(dataSource);
    }

    @AfterEach
    void removeWhatWasCommitted() {
        claims.forEach(claim -> committed.update("DELETE FROM billing_history WHERE billingmaster_no = ?", claim));
        new TransactionTemplate(transactions).executeWithoutResult(_ -> stored.reversed().forEach(
                row -> entityManager.remove(entityManager.contains(row) ? row : entityManager.merge(row))));
    }

    private <T> T store(T row) {
        new TransactionTemplate(transactions).executeWithoutResult(_ -> entityManager.persist(row));
        stored.add(row);
        return row;
    }

    private int claimWithoutInvoice(int invoice, String status) {
        Billingmaster claim = new Billingmaster();
        claim.setBillingNo(invoice);
        claim.setBillingstatus(status);
        claim.setBillAmount("25.50");
        claim.setPractitionerNo("FAKE01");
        int number = store(claim).getBillingmasterNo();
        claims.add(number);
        return number;
    }

    private int claim(String status) {
        Billing invoice = new Billing();
        invoice.setStatus("O");
        invoice.setProviderNo("999998");
        invoice.setBillingtype("MSP");
        invoice.setAppointmentNo(0);
        return claimWithoutInvoice(store(invoice).getId(), status);
    }

    /** A line of a remittance; MSP writes the amounts in cents. */
    private void paid(int claim, String cents, String explanation) {
        TeleplanS00 line = new TeleplanS00();
        line.setS00Type("S01");
        line.setS21Id(0);
        line.setOfficeNo("%07d".formatted(claim));
        line.setBillAmount("0002550");
        line.setPaidAmount(cents);
        line.setExp1("FA");
        line.setExp2(explanation);
        store(line);
    }

    private String status(int claim) {
        return committed.queryForObject("SELECT billingstatus FROM billingmaster WHERE billingmaster_no = ?", String.class, claim);
    }

    /** Each entry as amount and kind of payment; 10 is an internal adjustment. */
    private List<String> history(int claim) {
        return committed.query("SELECT amount_received, payment_type_id FROM billing_history WHERE billingmaster_no = ?",
                (row, _) -> row.getString(1) + " " + row.getString(2), claim);
    }

    @ParameterizedTest
    @CsvSource({"0002000, 5.5 10", "0003000, -4.5 10"})
    void shouldAdjustTheDifference_andSettleTheClaim(String cents, String adjustment) {
        int claim = claim("E");
        paid(claim, cents, "BG");

        assertThat(service.settleAll()).isEmpty();
        assertThat(history(claim)).containsExactly(adjustment);
        assertThat(status(claim)).isEqualTo("S");

        assertThat(service.settleAll()).isEmpty();
        assertThat(history(claim)).as("nothing is adjusted twice").hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"S, 0002000, BG", "O, 0002000, BG", "E, 0002550, BG", "E, 0002000, BK"})
    void shouldLeaveTheClaim_whenItWaitsForNoSuchAdjustment(String status, String cents, String explanation) {
        int claim = claim(status);
        paid(claim, cents, explanation);

        assertThat(service.settleAll()).isEmpty();

        assertThat(history(claim)).isEmpty();
        assertThat(status(claim)).isEqualTo(status);
    }

    @Test
    void shouldNameTheClaimsWithoutRecords_andSettleTheOthers() {
        paid(NOBODY, "0002000", "BG");
        int withoutInvoice = claimWithoutInvoice(NOBODY, "E");
        paid(withoutInvoice, "0002000", "BG");
        int complete = claim("E");
        paid(complete, "0002000", "BG");

        assertThat(service.settleAll()).containsExactlyInAnyOrder(NOBODY, withoutInvoice);

        assertThat(status(withoutInvoice)).isEqualTo("E");
        assertThat(history(withoutInvoice)).isEmpty();
        assertThat(status(complete)).isEqualTo("S");
    }

    /** A record without a readable number, or with zeros, belongs to no claim: nothing is adjusted and nothing is missing. */
    @Test
    void shouldReadOverARecord_withoutTheNumberOfAClaim() {
        paid(0, "0002000", "BG");
        BillingmasterDAO claimsOfTheTest = mock(BillingmasterDAO.class);

        assertThat(service.settleAll()).isEmpty();
        assertThat(new BgClaimSettlementService(remittanceLines, claimsOfTheTest, transactions).settleAll()).isEmpty();

        verifyNoInteractions(claimsOfTheTest);
    }

    /** The page names the claims that were left out. The log must not. */
    @Test
    void shouldNotWriteTheNumbersOfClaims_intoTheLog() {
        paid(NOBODY, "0002000", "BG");

        try (LogCapture settlement = LogCapture.forLogger(BgClaimSettlementService.class);
             LogCapture balance = LogCapture.forLogger(MSPReconcile.class);
             LogCapture history = LogCapture.forLogger(BillingHistoryDAO.class)) {
            assertThat(service.settleAll()).containsExactly(NOBODY);

            assertThat(Stream.of(settlement, balance, history).flatMap(log -> log.messages().stream()))
                    .noneMatch(message -> message.contains(String.valueOf(NOBODY)));
        }
    }

    @Test
    void shouldStoreNoAdjustment_whenTheClaimCannotBeSettled() {
        int claim = claim("E");
        paid(claim, "0002000", "BG");
        Billingmaster broken = spy(new Billingmaster());
        broken.setBillingstatus("E");
        doThrow(new IllegalStateException("FAKE failure")).when(broken).setBillingstatus(any());
        BillingmasterDAO claimsOfTheTest = mock(BillingmasterDAO.class);
        when(claimsOfTheTest.lockForRemittance(claim)).thenReturn(broken);

        var settlement = new BgClaimSettlementService(remittanceLines, claimsOfTheTest, transactions);
        assertThatThrownBy(settlement::settleAll)
                .isInstanceOf(IllegalStateException.class).hasMessage("FAKE failure");

        assertThat(history(claim)).isEmpty();
        assertThat(status(claim)).isEqualTo("E");
    }

    /** A remittance that is imported at the same time settles the claim first. */
    @Test
    void shouldAdjustNothing_whenTheClaimWasSettledWhileItWaited() throws Exception {
        int claim = claim("E");
        paid(claim, "0002000", "BG");
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try (Connection remittance = dataSource.getConnection();
             PreparedStatement settle = remittance.prepareStatement(
                     "UPDATE billingmaster SET billingstatus = 'S' WHERE billingmaster_no = ?")) {
            remittance.setAutoCommit(false);
            settle.setInt(1, claim);
            settle.executeUpdate();

            Future<List<Integer>> skipped = worker.submit(service::settleAll);
            LockWaitObserver.awaitBlockedBy(remittance, skipped, "The settlement did not wait for the import");
            remittance.commit();

            assertThat(skipped.get(10, TimeUnit.SECONDS)).isEmpty();
        } finally {
            worker.shutdownNow();
        }
        assertThat(history(claim)).isEmpty();
        assertThat(status(claim)).isEqualTo("S");
    }
}
