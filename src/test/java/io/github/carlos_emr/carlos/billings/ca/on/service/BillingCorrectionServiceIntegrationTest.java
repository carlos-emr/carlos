/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONRepoDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.Mockito.when;

/**
 * Integration test for {@link BillingCorrectionService} exercised through
 * {@link CarlosTestBase}'s real Spring context + H2 database.
 *
 * <p>Where the {@code BillingCorrectionServiceValidationThrowsUnitTest}
 * verifies the validation throws fast against mocked DAOs, this test
 * exercises the happy-path persistence chain end-to-end so a future
 * refactor that drifts the cross-DAO interaction (e.g. forgets to flush
 * the Hibernate session before the JPA reads) fails loudly. Closes the
 * Phase&nbsp;1 plan slot for "1 transactional integration test for
 * BillingCorrectionService" that was carved out when the round originally
 * shipped.</p>
 *
 * <p>The production service is transactional; this test instantiates it directly
 * with autowired DAO collaborators — but the surrounding test context
 * provides JPA + standalone Hibernate session + transactional rollback,
 * which is what makes the "transactional" qualifier in the original plan
 * meaningful. Each test runs inside the {@link Transactional} envelope
 * inherited from the base class and rolls back at the end, so cross-test
 * isolation is preserved without manual tear-down.</p>
 *
 * @since 2026-04-26
 */
@DisplayName("BillingCorrectionService integration")
@Tag("integration")
@Tag("billing")
@Transactional
public class BillingCorrectionServiceIntegrationTest extends CarlosTestBase {

    // Real DAOs — addThirdPartyPayment exercises these end-to-end.
    @Autowired
    private BillingONCHeader1Dao bCh1Dao;
    @Autowired
    private BillingONPaymentDao bPaymentDao;
    @Autowired
    private BillingPaymentTypeDao billingPaymentTypeDao;
    @Autowired
    private BillingONExtDao billExtDao;
    @Autowired
    private BillingServiceDao scheduleDao;

    // Unused by addThirdPartyPayment — only updateInvoice touches these.
    // Mocked rather than autowired so this test doesn't need to register
    // the @Service-annotated BillingONService in the test context (which
    // only auto-scans @Repository beans).
    private BillingONRepoDao billRepoDao;
    private ProviderDao providerDao;
    private BillingServiceDao billingServiceDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private BillingCorrectionService service;
    private MockHttpServletRequest request;
    private LoggedInInfo loggedInInfo;

    private BillingONCHeader1 persistedHeader;
    private BillingPaymentType persistedPaymentType;

    @BeforeEach
    void setUp() {
        billRepoDao = Mockito.mock(BillingONRepoDao.class);
        providerDao = Mockito.mock(ProviderDao.class);
        billingServiceDao = Mockito.mock(BillingServiceDao.class);

        service = new BillingCorrectionService(
                bPaymentDao, bCh1Dao, billExtDao, billingPaymentTypeDao,
                billRepoDao, providerDao, billingServiceDao, org.mockito.Mockito.mock(BillingCorrectionAccessService.class));

        request = new MockHttpServletRequest();
        loggedInInfo = Mockito.mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        persistedPaymentType = createAndPersistPaymentType("CASH-IT");
        persistedHeader = createAndPersistHeader(100, "999998");
    }

    /**
     * Happy path: a valid bill + valid form parameters drives the service to
     * persist a {@link BillingONPayment} and updates the header's running
     * paid amount. End-to-end check that the {@code bCh1Dao.find} →
     * {@code billingPaymentTypeDao.find} → {@code bPaymentDao.createPayment}
     * chain works against the real persistence context.
     */
    @Test
    @DisplayName("should persist payment and update bill paid total when params valid")
    void shouldPersistPaymentAndUpdateBillPaidTotal_whenParamsValid() {
        request.setParameter("billing_no", String.valueOf(persistedHeader.getId()));
        request.setParameter("amtPaid", "25.00");
        request.setParameter("payMethod", String.valueOf(persistedPaymentType.getId()));
        request.setParameter("payType", "P");

        String result = service.addThirdPartyPayment(loggedInInfo, request);

        assertThat(result).isEqualTo("success");

        // BillingONCHeader1Dao / BillingONPaymentDao both extend AbstractDaoImpl
        // which uses the JPA EntityManager — flush() pushes pending writes
        // (the new payment row + the bCh1.paid mutation) to the DB; clear()
        // forces the next read to round-trip rather than serve a stale L1
        // entity.
        entityManager.flush();
        entityManager.clear();

        List<BillingONPayment> payments = entityManager
                .createQuery("FROM BillingONPayment p WHERE p.billingNo = :id", BillingONPayment.class)
                .setParameter("id", persistedHeader.getId())
                .getResultList();
        assertThat(payments)
                .as("addThirdPartyPayment should persist exactly one BillingONPayment row")
                .hasSize(1);

        // Read via the Hibernate path used by the service so we observe the
        // post-merge state. JPA EntityManager.find() pulls from a separate
        // L1 cache that may not see the Hibernate-side write.
        BillingONCHeader1 reloaded = bCh1Dao.find(persistedHeader.getId());
        assertThat(reloaded.getPaid())
                .as("bCh1.paid should be incremented by the payment amount on a P-type")
                .isEqualByComparingTo(new BigDecimal("25.00"));
    }

    /**
     * The validator must throw {@link BillingValidationException} BEFORE any
     * DAO write happens — a bad amount must not leave a half-persisted
     * payment behind. Verified end-to-end against H2: no
     * {@link BillingONPayment} row may exist for this header after the
     * exception bubbles.
     */
    @Test
    @DisplayName("should not persist payment when amtPaid is non-numeric")
    void shouldNotPersistPayment_whenAmtPaidNonNumeric() {
        request.setParameter("billing_no", String.valueOf(persistedHeader.getId()));
        request.setParameter("amtPaid", "not-a-number");
        request.setParameter("payMethod", String.valueOf(persistedPaymentType.getId()));
        request.setParameter("payType", "P");

        assertThatThrownBy(() -> service.addThirdPartyPayment(loggedInInfo, request))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("not a valid number");

        hibernateTemplate.flush();
        entityManager.clear();

        List<BillingONPayment> payments = entityManager
                .createQuery("FROM BillingONPayment p WHERE p.billingNo = :id", BillingONPayment.class)
                .setParameter("id", persistedHeader.getId())
                .getResultList();
        assertThat(payments)
                .as("rejected payment must not leave any BillingONPayment row behind")
                .isEmpty();
    }

    /**
     * Refund path ({@code payType="R"}). The {@code createPayment} contract
     * subtracts the amount from the bill's running {@code paid} total
     * (R-type is the negative of P-type); the service then adds it to the
     * invoice's running {@code "refund"} {@code BillingONExt} row.
     */
    @Test
    @DisplayName("should persist refund payment and decrement bill paid total")
    void shouldPersistRefundPaymentAndDecrementBillPaidTotal_whenPayTypeIsRefund() {
        request.setParameter("billing_no", String.valueOf(persistedHeader.getId()));
        request.setParameter("amtPaid", "10.00");
        request.setParameter("payMethod", String.valueOf(persistedPaymentType.getId()));
        request.setParameter("payType", "R");

        String result = service.addThirdPartyPayment(loggedInInfo, request);

        assertThat(result).isEqualTo("success");
        entityManager.flush();
        entityManager.clear();

        List<BillingONPayment> payments = entityManager
                .createQuery("FROM BillingONPayment p WHERE p.billingNo = :id", BillingONPayment.class)
                .setParameter("id", persistedHeader.getId())
                .getResultList();
        assertThat(payments).hasSize(1);

        BillingONCHeader1 reloaded = bCh1Dao.find(persistedHeader.getId());
        assertThat(reloaded.getPaid())
                .as("R-type payment subtracts from the running paid total: 0.00 - 10.00 = -10.00")
                .isEqualByComparingTo("-10.00");
    }

    @Test
    @DisplayName("should reject when billing_no is missing")
    void shouldThrowAndNotPersist_whenBillingNoIsMissing() {
        request.setParameter("amtPaid", "25.00");
        request.setParameter("payMethod", String.valueOf(persistedPaymentType.getId()));
        request.setParameter("payType", "P");
        // billing_no parameter intentionally absent

        assertThatThrownBy(() -> service.addThirdPartyPayment(loggedInInfo, request))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("invalid billing_no");

        assertNoPaymentRowsForHeader();
    }

    @Test
    @DisplayName("should reject when billing_no resolves to no row (404)")
    void shouldThrowAndNotPersist_whenBillNotFound() {
        request.setParameter("billing_no", "99999999");  // no header exists with this id
        request.setParameter("amtPaid", "25.00");
        request.setParameter("payMethod", String.valueOf(persistedPaymentType.getId()));
        request.setParameter("payType", "P");

        assertThatThrownBy(() -> service.addThirdPartyPayment(loggedInInfo, request))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("not found");

        assertNoPaymentRowsForHeader();
    }

    @Test
    @DisplayName("should reject when amtPaid is missing")
    void shouldThrowAndNotPersist_whenAmtPaidMissing() {
        request.setParameter("billing_no", String.valueOf(persistedHeader.getId()));
        request.setParameter("payMethod", String.valueOf(persistedPaymentType.getId()));
        request.setParameter("payType", "P");
        // amtPaid intentionally absent — covers the null branch separately
        // from the "amount is non-numeric" branch in the existing test.

        assertThatThrownBy(() -> service.addThirdPartyPayment(loggedInInfo, request))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("amount is missing");

        assertNoPaymentRowsForHeader();
    }

    @Test
    @DisplayName("should reject when payMethod is not configured")
    void shouldThrowAndNotPersist_whenPayMethodInvalid() {
        request.setParameter("billing_no", String.valueOf(persistedHeader.getId()));
        request.setParameter("amtPaid", "25.00");
        request.setParameter("payMethod", "99999");  // no BillingPaymentType row with this id
        request.setParameter("payType", "P");

        assertThatThrownBy(() -> service.addThirdPartyPayment(loggedInInfo, request))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("pay-method");

        assertNoPaymentRowsForHeader();
    }

    @Test
    @DisplayName("should reject when payType is neither P nor R")
    void shouldThrowAndNotPersist_whenPayTypeInvalid() {
        request.setParameter("billing_no", String.valueOf(persistedHeader.getId()));
        request.setParameter("amtPaid", "25.00");
        request.setParameter("payMethod", String.valueOf(persistedPaymentType.getId()));
        request.setParameter("payType", "X");  // not P or R

        assertThatThrownBy(() -> service.addThirdPartyPayment(loggedInInfo, request))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("pay-type");

        assertNoPaymentRowsForHeader();
    }

    @Test
    @DisplayName("should aggregate two separate payments against the same bill")
    void shouldAggregatePaidTotal_acrossTwoSequentialPayments() {
        // Sequential add of two P-type payments — bill.paid should reflect
        // the running sum, and two BillingONPayment rows should exist.
        request.setParameter("billing_no", String.valueOf(persistedHeader.getId()));
        request.setParameter("payMethod", String.valueOf(persistedPaymentType.getId()));
        request.setParameter("payType", "P");

        request.setParameter("amtPaid", "15.00");
        service.addThirdPartyPayment(loggedInInfo, request);
        request.setParameter("amtPaid", "10.00");
        service.addThirdPartyPayment(loggedInInfo, request);

        entityManager.flush();
        entityManager.clear();

        List<BillingONPayment> payments = entityManager
                .createQuery("FROM BillingONPayment p WHERE p.billingNo = :id", BillingONPayment.class)
                .setParameter("id", persistedHeader.getId())
                .getResultList();
        assertThat(payments).hasSize(2);

        BillingONCHeader1 reloaded = bCh1Dao.find(persistedHeader.getId());
        assertThat(reloaded.getPaid()).isEqualByComparingTo("25.00");
    }

    @ParameterizedTest
    @ValueSource(strings = {"HCP", "RMB", "WCB"})
    void shouldPersistSettlementAndPaidBalance_whenMinistryInvoiceIsSettled(String payProgram) {
        persistedHeader.setPayProgram(payProgram);
        persistedHeader.setPaid(new BigDecimal("12.50"));
        prepareCorrection(payProgram);
        // The Flyway schema persists payment dates to whole seconds.
        long before = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toEpochMilli();

        assertThat(service.updateInvoice(loggedInInfo, request)).isEqualTo("submitClose");
        entityManager.flush();
        entityManager.clear();

        BillingONCHeader1 reloaded = bCh1Dao.find(persistedHeader.getId());
        List<BillingONPayment> payments = bPaymentDao.listPaymentsByBillingNo(reloaded.getId());
        assertThat(payments).hasSize(1);
        BillingONPayment payment = payments.getFirst();
        assertThat(payment.getBillingNo()).isEqualTo(reloaded.getId());
        assertThat(payment.getBillingONCheader1().getId()).isEqualTo(reloaded.getId());
        assertThat(payment.getTotal_payment()).isEqualByComparingTo("37.50");
        assertThat(payment.getCreator()).isEqualTo("999998");
        assertThat(payment.getPaymentTypeId()).isZero();
        assertThat(payment.getPaymentDate().getTime()).isBetween(before, System.currentTimeMillis());
        assertThat(reloaded.getPaid()).isEqualByComparingTo("50.00");
        assertThat(reloaded.getStatus()).isEqualTo("S");
        assertThat(billExtDao.getAccountVal(reloaded.getId(), BillingONExtDao.KEY_PAYMENT))
                .isEqualByComparingTo("50.00");
    }

    @Test
    void shouldNotDuplicateSettlement_whenSavedAgainOrReopenedAndResettled() {
        prepareCorrection("HCP");
        service.updateInvoice(loggedInInfo, request);
        request.setParameter("correctionVersion", currentVersion());
        service.updateInvoice(loggedInInfo, request);
        // Reopening an already paid invoice must not collect its amount again.
        request.setParameter("status", "O");
        request.setParameter("correctionVersion", currentVersion());
        service.updateInvoice(loggedInInfo, request);
        request.setParameter("status", "S");
        request.setParameter("correctionVersion", currentVersion());
        service.updateInvoice(loggedInInfo, request);
        entityManager.flush();
        entityManager.clear();

        assertThat(bPaymentDao.listPaymentsByBillingNo(persistedHeader.getId())).hasSize(1);
        BillingONCHeader1 reloaded = bCh1Dao.find(persistedHeader.getId());
        assertThat(reloaded.getPaid()).isEqualByComparingTo("50.00");
        assertThat(reloaded.getStatus()).isEqualTo("S");
    }

    @Test
    void shouldUseCorrectedItemTotal_whenSettlingDuringFeeEdit() {
        BillingONItem item = new BillingONItem();
        item.setCh1Id(persistedHeader.getId());
        item.setServiceCode("A007A");
        item.setServiceCount("1");
        item.setFee("50.00");
        item.setDx("250");
        item.setServiceDate(java.sql.Date.valueOf("2026-03-04"));
        item.setStatus("O");
        persistedHeader.addBillingItem(item);
        entityManager.flush();
        entityManager.clear();
        prepareCorrection("HCP");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "50.00");
        request.setParameter("servicecode0", "A007A");
        request.setParameter("billingunit0", "1");
        request.setParameter("billingamount0", "75.00");
        request.setParameter("itemStatus0", "S");

        service.updateInvoice(loggedInInfo, request);
        entityManager.flush();
        entityManager.clear();

        BillingONCHeader1 reloaded = bCh1Dao.find(persistedHeader.getId());
        assertThat(reloaded.getTotal()).isEqualByComparingTo("75.00");
        assertThat(reloaded.getPaid()).isEqualByComparingTo("75.00");
        assertThat(bPaymentDao.listPaymentsByBillingNo(reloaded.getId())).singleElement()
                .satisfies(payment -> assertThat(payment.getTotal_payment()).isEqualByComparingTo("75.00"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.5", "12.34"})
    void shouldPreservePrivateInvoiceTotal_whenCommentChangesOnFractionalUnits(String units) {
        persistedHeader.setPayProgram("PAT");
        persistedHeader.setTotal(new BigDecimal("30.00"));
        persistItem("A007A", units, "30.00");
        prepareCorrection("PAT");
        request.setParameter("status", "O");
        request.setParameter("oldStatus", "thirdParty");
        renderRow(0, "A007A", units, "30.00");
        request.setParameter("comment", "corrected comment");

        service.updateInvoice(loggedInInfo, request);

        BillingONCHeader1 reloaded = reloadWithItems();
        assertThat(reloaded.getBillingItems()).singleElement().satisfies(item -> {
            assertThat(item.getServiceCount()).isEqualTo(units);
            assertThat(item.getFee()).isEqualTo("30.00");
        });
        assertThat(reloaded.getTotal()).isEqualByComparingTo("30.00");
    }

    @ParameterizedTest
    @ValueSource(strings = {"O", "D"})
    void shouldPreserveImportedLine_whenCorrectingOnlyTheClaimHeader(String targetStatus) {
        persistedHeader.setPayProgram("HCP");
        persistedHeader.setTotal(new BigDecimal("30.00"));
        BillingONItem line = persistItem("A007A", "100", "30.00", "O");
        prepareCorrection("HCP");
        renderRow(0, "A007A", "100", "30.00");
        request.setParameter("status", targetStatus);
        request.setParameter("comment", "Administrative correction");
        request.setParameter("xml_diagnostic_detail", "250");

        service.updateInvoice(loggedInInfo, request);

        BillingONCHeader1 saved = reloadWithItems();
        assertThat(saved.getStatus()).isEqualTo(targetStatus);
        assertThat(saved.getComment()).isEqualTo("Administrative correction");
        assertThat(saved.getTotal()).isEqualByComparingTo("30.00");
        assertThat(saved.getBillingItems()).hasSize(1);
        BillingONItem retained = itemWithId(saved, line.getId());
        assertThat(retained.getStatus()).isEqualTo(targetStatus);
        assertThat(retained.correctionStatus()).isEqualTo(BillingONItem.OPEN);
        assertThat(saved.correctionItems()).containsExactly(retained);
        assertThat(retained.getServiceCount()).isEqualTo("100");
        assertThat(retained.getFee()).isEqualTo("30.00");
    }

    @Test
    void shouldRejectInvalidUnits_whenANewMinistryLineIsAdded() {
        persistItem("A007A", "1", "30.00");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        renderRow(0, "A007A", "1", "30.00");
        postRow(1, "K005A", "100", "40.00");

        assertThatThrownBy(() -> service.updateInvoice(loggedInInfo, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(BillingCorrectionRefusedException.Reason.INVALID_UNITS));
    }

    @ParameterizedTest
    @CsvSource({"HCP,40.00", "PAT,30.00"})
    void shouldRefuseLegacyUnits_whenFeeChangesOrPrivateClaimMovesToTheMinistry(String storedProgram, String fee) {
        persistedHeader.setPayProgram(storedProgram);
        persistedHeader.setTotal(new BigDecimal("30.00"));
        persistItem("A007A", "100", "30.00");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        renderRow(0, "A007A", "100", "30.00");
        postRow(0, "A007A", "100", fee);

        assertThatThrownBy(() -> service.updateInvoice(loggedInInfo, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(BillingCorrectionRefusedException.Reason.INVALID_UNITS));
        assertThat(reloadWithItems().getBillingItems()).singleElement()
                .satisfies(item -> assertThat(item.getFee()).isEqualTo("30.00"));
    }

    @Test
    void shouldUseOneUnit_whenTheCorrectionQuantityIsBlank() {
        persistItem("A007A", "1", "30.00");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        renderRow(0, "A007A", "1", "30.00");
        postRow(0, "A007A", "", "30.00");

        service.updateInvoice(loggedInInfo, request);

        assertThat(reloadWithItems().getBillingItems()).singleElement().satisfies(item -> {
            assertThat(item.getServiceCount()).isEqualTo("1");
            assertThat(item.getFee()).isEqualTo("30.00");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"123456", "two"})
    void shouldRefuseInvalidPrivateQuantity_whenCorrectingAnInvoice(String units) {
        persistedHeader.setPayProgram("PAT");
        persistedHeader.setTotal(new BigDecimal("30.00"));
        persistItem("A007A", "1.5", "30.00");
        prepareCorrection("PAT");
        request.setParameter("status", "O");
        request.setParameter("oldStatus", "thirdParty");
        renderRow(0, "A007A", "1.5", "30.00");
        postRow(0, "A007A", units, "30.00");

        assertThatThrownBy(() -> service.updateInvoice(loggedInInfo, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(BillingCorrectionRefusedException.Reason.INVALID_UNITS));
        assertThat(reloadWithItems().getBillingItems()).singleElement()
                .satisfies(item -> assertThat(item.getServiceCount()).isEqualTo("1.5"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "1.5", "100"})
    void shouldRefuseMinistryUnits_whenCorrectingAClaim(String units) {
        persistItem("A007A", "1", "30.00");
        prepareCorrection("HCP");
        renderRow(0, "A007A", "1", "30.00");
        postRow(0, "A007A", units, "30.00");

        assertThatThrownBy(() -> service.updateInvoice(loggedInInfo, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(BillingCorrectionRefusedException.Reason.INVALID_UNITS));
        assertThat(reloadWithItems().getBillingItems()).singleElement()
                .satisfies(item -> assertThat(item.getServiceCount()).isEqualTo("1"));
    }

    @Test
    void shouldRefuseNegativeMinistryFee_evenWhenClaimTotalWouldRemainPositive() {
        persistItem("A007A", "1", "30.00");
        persistItem("K005A", "1", "20.00");
        prepareCorrection("HCP");
        renderRow(0, "A007A", "1", "30.00");
        renderRow(1, "K005A", "1", "20.00");
        postRow(0, "A007A", "1", "-5.00");

        assertThatThrownBy(() -> service.updateInvoice(loggedInInfo, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(BillingCorrectionRefusedException.Reason.NEGATIVE_MINISTRY_FEE));
        assertThat(reloadWithItems().getBillingItems()).extracting(BillingONItem::getFee)
                .containsExactlyInAnyOrder("30.00", "20.00");
    }

    @Test
    void shouldScaleTheUnitFee_whenOnlyTheUnitCountIsCorrected() {
        // The correction page shows and posts back the stored line total (2 x $10.00 = $20.00).
        persistItem("A007A", "2", "20.00");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "2", "20.00");
        request.setParameter("servicecode0", "A007A");
        request.setParameter("billingunit0", "3");
        request.setParameter("billingamount0", "20.00");

        service.updateInvoice(loggedInInfo, request);
        entityManager.flush();
        entityManager.clear();

        BillingONCHeader1 reloaded = bCh1Dao.findWithItems(persistedHeader.getId());
        assertThat(reloaded.getBillingItems()).singleElement().satisfies(item -> {
            assertThat(item.getServiceCount()).isEqualTo("3");
            assertThat(item.getFee()).isEqualTo("30.00");
        });
        assertThat(reloaded.getTotal()).isEqualByComparingTo("30.00");
    }

    @Test
    void shouldPreserveAnUndatedLegacyLineWithoutAnAudit_whenItsEditAndSpareRowAreUnchanged() {
        BillingONItem item = persistItem("A007A", "1", "20.00", "O");
        // Model the nullable date on an imported header; the entry-page setter requires a date.
        entityManager.createQuery("UPDATE BillingONCHeader1 h SET h.billingDate = null WHERE h.id = :id")
                .setParameter("id", persistedHeader.getId()).executeUpdate();
        entityManager.find(BillingONItem.class, item.getId()).setServiceDate(null);
        entityManager.flush();
        entityManager.clear();
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_appointment_date", "");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "20.00");
        // The browser renders all three originals and edited fields on an unused row as blank.
        renderRow(1, "", "", "");

        service.updateInvoice(loggedInInfo, request);

        BillingONCHeader1 reloaded = reloadWithItems();
        assertThat(reloaded.getBillingItems()).singleElement().satisfies(stored -> {
            assertThat(stored.getId()).isEqualTo(item.getId());
            assertThat(stored.getServiceDate()).isNull();
        });
        assertThat(reloaded.getBillingDate()).isNull();
        assertThat(reloaded.getTotal()).isEqualByComparingTo("20.00");
        assertThat(auditedItemIds()).isEmpty();
    }

    @Test
    void shouldAuditTheExistingLine_whenOnlyItsServiceDateChanges() {
        BillingONItem item = persistItem("A007A", "1", "20.00", "O");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_appointment_date", "2026-03-05");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "20.00");

        service.updateInvoice(loggedInInfo, request);

        assertThat(reloadWithItems().getBillingItems()).singleElement().satisfies(stored -> {
            assertThat(stored.getId()).isEqualTo(item.getId());
            assertThat(stored.getServiceDate()).isEqualTo(java.sql.Date.valueOf("2026-03-05"));
            assertThat(stored.getFee()).isEqualTo("20.00");
        });
        assertThat(auditedItemIds()).containsExactly(item.getId());
    }

    @Test
    void shouldPreserveStoredUnitsAndFee_whenALegacyCorrectionPostsNonnumericUnits() {
        BillingONItem original = persistItem("A007A", "2", "20.00", "O");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "2", "20.00");
        request.setParameter("billingunit0", "two");

        // Invalid input must not silently change the quantity or reduce the bill.
        assertThatThrownBy(() -> service.updateInvoice(loggedInInfo, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(BillingCorrectionRefusedException.Reason.INVALID_UNITS));

        assertThat(reloadWithItems().getBillingItems()).singleElement().satisfies(item -> {
            assertThat(item.getId()).isEqualTo(original.getId());
            assertThat(item.getServiceCount()).isEqualTo("2");
            assertThat(item.getFee()).isEqualTo("20.00");
        });
        assertThat(auditedItemIds()).isEmpty();
    }

    @Test
    void shouldKeepTheTypedLineTotal_whenTheAmountIsCorrectedWithTheUnitCount() {
        persistItem("A007A", "2", "20.00");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "2", "20.00");
        request.setParameter("servicecode0", "A007A");
        request.setParameter("billingunit0", "3");
        request.setParameter("billingamount0", "33.00");

        service.updateInvoice(loggedInInfo, request);
        entityManager.flush();
        entityManager.clear();

        assertThat(bCh1Dao.findWithItems(persistedHeader.getId()).getBillingItems()).singleElement()
                .satisfies(item -> assertThat(item.getFee()).isEqualTo("33.00"));
    }

    @Test
    void shouldPriceTheNewUnitCountOnce_whenTheAmountIsClearedWithTheUnitCount() {
        persistItem("A007A", "2", "20.00");
        BillingService schedule = datedCode("A007A", "ON", "2026-02-01", "10.00");
        schedule.setTerminationDate(java.sql.Date.valueOf("9999-12-31"));
        when(billingServiceDao.findByServiceCodes(List.of("A007A"))).thenReturn(List.of(schedule));
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "2", "20.00");
        request.setParameter("servicecode0", "A007A");
        request.setParameter("billingunit0", "3");
        request.setParameter("billingamount0", "");

        service.updateInvoice(loggedInInfo, request);
        entityManager.flush();
        entityManager.clear();

        assertThat(bCh1Dao.findWithItems(persistedHeader.getId()).getBillingItems()).singleElement()
                .satisfies(item -> assertThat(item.getFee()).isEqualTo("30.00"));
    }

    @Test
    void shouldRecordTypeAmountAndCreatorOnThePaymentRow_whenAThirdPartyPaymentIsAdded() {
        request.setParameter("billing_no", String.valueOf(persistedHeader.getId()));
        request.setParameter("amtPaid", "25.00");
        request.setParameter("payMethod", String.valueOf(persistedPaymentType.getId()));
        request.setParameter("payType", "P");

        service.addThirdPartyPayment(loggedInInfo, request);
        entityManager.flush();
        entityManager.clear();

        assertThat(bPaymentDao.listPaymentsByBillingNo(persistedHeader.getId())).singleElement().satisfies(payment -> {
            assertThat(payment.getPaymentTypeId()).isEqualTo(persistedPaymentType.getId());
            assertThat(payment.getTotal_payment()).isEqualByComparingTo("25.00");
            assertThat(payment.getTotal_refund()).isEqualByComparingTo("0.00");
            assertThat(payment.getCreator()).isEqualTo("999998");
        });
        assertThat(billExtDao.getAccountVal(persistedHeader.getId(), BillingONExtDao.KEY_PAYMENT))
                .isEqualByComparingTo("25.00");
    }

    @Test
    void shouldRecordTheAmountAsARefund_whenAThirdPartyRefundIsAdded() {
        request.setParameter("billing_no", String.valueOf(persistedHeader.getId()));
        request.setParameter("amtPaid", "10.00");
        request.setParameter("payMethod", String.valueOf(persistedPaymentType.getId()));
        request.setParameter("payType", "R");

        service.addThirdPartyPayment(loggedInInfo, request);
        entityManager.flush();
        entityManager.clear();

        assertThat(bPaymentDao.listPaymentsByBillingNo(persistedHeader.getId())).singleElement().satisfies(payment -> {
            assertThat(payment.getTotal_refund()).isEqualByComparingTo("10.00");
            assertThat(payment.getTotal_payment()).isEqualByComparingTo("0.00");
        });
        assertThat(billExtDao.getAccountVal(persistedHeader.getId(), BillingONExtDao.KEY_REFUND))
                .isEqualByComparingTo("10.00");
    }

    @Test
    void shouldKeepOneRunningTotalExtensionRow_whenTwoPaymentsAreAdded() {
        request.setParameter("billing_no", String.valueOf(persistedHeader.getId()));
        request.setParameter("amtPaid", "15.00");
        request.setParameter("payMethod", String.valueOf(persistedPaymentType.getId()));
        request.setParameter("payType", "P");
        service.addThirdPartyPayment(loggedInInfo, request);
        request.setParameter("amtPaid", "20.00");
        service.addThirdPartyPayment(loggedInInfo, request);
        entityManager.flush();
        entityManager.clear();

        // A second "payment" row made every single-row lookup of the key fail.
        assertThat(entityManager.createQuery(
                        "SELECT COUNT(e) FROM BillingONExt e WHERE e.billingNo = :id AND e.keyVal = 'payment'", Long.class)
                .setParameter("id", persistedHeader.getId())
                .getSingleResult()).isEqualTo(1L);
        assertThat(billExtDao.getAccountVal(persistedHeader.getId(), BillingONExtDao.KEY_PAYMENT))
                .isEqualByComparingTo("35.00");
    }

    @Test
    void shouldRecordThePaymentDateAsTheSettleDate_whenAThirdPartyPaymentIsAdded() {
        request.setParameter("billing_no", String.valueOf(persistedHeader.getId()));
        request.setParameter("amtPaid", "15.00");
        request.setParameter("payMethod", String.valueOf(persistedPaymentType.getId()));
        request.setParameter("payType", "P");
        service.addThirdPartyPayment(loggedInInfo, request);
        service.addThirdPartyPayment(loggedInInfo, request);
        entityManager.flush();
        entityManager.clear();

        // Billing History shows the invoice's payDate row as its settle date.
        List<BillingONExt> payDates =
                billExtDao.findByBillingNoAndKey(persistedHeader.getId(), BillingONExtDao.KEY_PAY_DATE);
        assertThat(payDates).hasSize(1);
        assertThat(payDates.get(0).getValue())
                .startsWith(new SimpleDateFormat("yyyy-MM-dd").format(new Date()));
        assertThat(payDates.get(0).getStatus()).isEqualTo('1');
    }

    @Test
    void shouldNotCollectAgain_whenAPrivateInvoiceIsReopenedAndSettledAgain() {
        persistedHeader.setPayProgram("PAT");
        prepareCorrection("PAT");
        service.updateInvoice(loggedInInfo, request);
        request.setParameter("status", "O");
        request.setParameter("correctionVersion", currentVersion());
        service.updateInvoice(loggedInInfo, request);
        request.setParameter("status", "S");
        request.setParameter("correctionVersion", currentVersion());
        service.updateInvoice(loggedInInfo, request);
        entityManager.flush();
        entityManager.clear();

        assertThat(bPaymentDao.listPaymentsByBillingNo(persistedHeader.getId())).singleElement().satisfies(payment -> {
            assertThat(payment.getTotal_payment()).isEqualByComparingTo("50.00");
            assertThat(payment.getPaymentTypeId()).isZero();
        });
        assertThat(bCh1Dao.find(persistedHeader.getId()).getPaid()).isEqualByComparingTo("50.00");
    }

    @ParameterizedTest
    @CsvSource({"100.00, 2, 3, 150.00", "10.01, 6, 9, 15.02"})
    void shouldSettleTheCorrectedTotal_whenAUnitChangeRaisesAThirdPartyBill(
            String total, String storedUnits, String newUnits, String expected) {
        persistedHeader.setTotal(new BigDecimal(total));
        persistedHeader.setPayProgram("PAT");
        persistItem("A007A", storedUnits, total);
        prepareCorrection("PAT");
        postUnitCorrection(storedUnits, newUnits, total);

        service.updateInvoice(loggedInInfo, request);
        entityManager.flush();
        entityManager.clear();

        BillingONCHeader1 reloaded = bCh1Dao.find(persistedHeader.getId());
        assertThat(reloaded.getTotal()).isEqualByComparingTo(expected);
        assertThat(reloaded.getPaid()).isEqualByComparingTo(expected);
        assertThat(reloaded.getStatus()).isEqualTo("S");
        assertThat(bPaymentDao.listPaymentsByBillingNo(reloaded.getId())).singleElement()
                .satisfies(payment -> assertThat(payment.getTotal_payment()).isEqualByComparingTo(expected));
        assertThat(billExtDao.getAccountVal(reloaded.getId(), BillingONExtDao.KEY_PAYMENT))
                .isEqualByComparingTo(expected);
    }

    @Test
    void shouldCollectOnlyTheRemainder_whenAPartlyPaidThirdPartyBillIsCorrectedAndSettled() {
        persistedHeader.setTotal(new BigDecimal("100.00"));
        persistedHeader.setPayProgram("PAT");
        persistItem("A007A", "2", "100.00");
        request.setParameter("billing_no", String.valueOf(persistedHeader.getId()));
        request.setParameter("amtPaid", "30.00");
        request.setParameter("payMethod", String.valueOf(persistedPaymentType.getId()));
        request.setParameter("payType", "P");
        service.addThirdPartyPayment(loggedInInfo, request);
        request = new MockHttpServletRequest();
        prepareCorrection("PAT");
        postUnitCorrection("2", "3", "100.00");

        service.updateInvoice(loggedInInfo, request);
        entityManager.flush();
        entityManager.clear();

        BillingONCHeader1 reloaded = bCh1Dao.find(persistedHeader.getId());
        assertThat(bPaymentDao.listPaymentsByBillingNo(reloaded.getId()))
                .extracting(BillingONPayment::getTotal_payment)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .containsExactlyInAnyOrder(new BigDecimal("30.00"), new BigDecimal("120.00"));
        assertThat(reloaded.getPaid()).isEqualByComparingTo("150.00");
        assertThat(billExtDao.getAccountVal(reloaded.getId(), BillingONExtDao.KEY_PAYMENT))
                .isEqualByComparingTo("150.00");
    }

    @Test
    void shouldAddANewLine_whenACodeIsPostedAgainAfterItsLineWasDeleted() {
        BillingONItem deleted = persistItem("A007A", "1", "99.00", "D");
        persistItem("A007A", "1", "30.00");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        // The page renders only the active line.
        renderRow(0, "A007A", "1", "30.00");

        service.updateInvoice(loggedInInfo, request);
        BillingONCHeader1 reloaded = reloadWithItems();

        // The deleted 99.00 line must not be matched and brought back.
        assertThat(itemWithId(reloaded, deleted.getId())).satisfies(item -> {
            assertThat(item.getStatus()).isEqualTo("D");
            assertThat(item.getFee()).isEqualTo("99.00");
        });
        assertThat(reloaded.getBillingItems()).filteredOn(BillingONItem::isActive).singleElement()
                .satisfies(item -> assertThat(item.getFee()).isEqualTo("30.00"));
        assertThat(reloaded.getTotal()).isEqualByComparingTo("30.00");
    }

    @Test
    void shouldCorrectEachLine_whenTwoLinesShareACode() {
        BillingONItem a = persistItem("A007A", "1", "30.00", "O");
        BillingONItem b = persistItem("A007A", "2", "60.00", "O");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "30.00");
        renderRow(1, "A007A", "2", "60.00");
        postRow(1, "A007A", "3", "60.00");

        service.updateInvoice(loggedInInfo, request);
        BillingONCHeader1 reloaded = reloadWithItems();

        assertThat(reloaded.getBillingItems()).hasSize(2).allSatisfy(item -> assertThat(item.isActive()).isTrue());
        assertThat(itemWithId(reloaded, a.getId())).satisfies(item -> {
            assertThat(item.getServiceCount()).isEqualTo("1");
            assertThat(item.getFee()).isEqualTo("30.00");
        });
        // 2 units for 60.00 are 30.00 each, so 3 units are 90.00.
        assertThat(itemWithId(reloaded, b.getId())).satisfies(item -> {
            assertThat(item.getServiceCount()).isEqualTo("3");
            assertThat(item.getFee()).isEqualTo("90.00");
        });
        assertThat(reloaded.getTotal()).isEqualByComparingTo("120.00");
    }

    @Test
    void shouldApplyEachEditToItsOwnLine_whenSameCodeLinesAreEditedIntoEachOthersValues() {
        // Line a is edited to b's old values and b to new units: a row must be paired with the
        // line it was rendered from, never with a line whose stored values equal its edit.
        BillingONItem a = persistItem("A007A", "1", "30.00", "O");
        BillingONItem b = persistItem("A007A", "2", "60.00", "O");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "30.00");
        renderRow(1, "A007A", "2", "60.00");
        postRow(0, "A007A", "2", "60.00");
        postRow(1, "A007A", "3", "60.00");
        request.setParameter("itemStatus1", "S");

        service.updateInvoice(loggedInInfo, request);
        BillingONCHeader1 reloaded = reloadWithItems();

        assertThat(itemWithId(reloaded, a.getId())).satisfies(item -> {
            assertThat(item.getServiceCount()).isEqualTo("2");
            assertThat(item.getFee()).isEqualTo("60.00");
            assertThat(item.getStatus()).isEqualTo("O");
        });
        // 2 units for 60.00 are 30.00 each, so 3 units are 90.00; the Settle box was row 2's.
        assertThat(itemWithId(reloaded, b.getId())).satisfies(item -> {
            assertThat(item.getServiceCount()).isEqualTo("3");
            assertThat(item.getFee()).isEqualTo("90.00");
            assertThat(item.getStatus()).isEqualTo("S");
        });
        assertThat(reloaded.getTotal()).isEqualByComparingTo("150.00");
        assertThat(auditedItemIds()).containsExactlyInAnyOrder(a.getId(), b.getId());
    }

    @Test
    void shouldChangeOnlyTheSecondLine_whenTwoIdenticalLinesShareACodeAndOnlyTheSecondIsEdited() {
        BillingONItem first = persistItem("A007A", "1", "30.00", "O");
        BillingONItem second = persistItem("A007A", "1", "30.00", "O");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "30.00");
        renderRow(1, "A007A", "1", "30.00");
        postRow(1, "A007A", "2", "30.00");

        service.updateInvoice(loggedInInfo, request);
        BillingONCHeader1 reloaded = reloadWithItems();

        assertThat(itemWithId(reloaded, first.getId())).satisfies(item -> {
            assertThat(item.getServiceCount()).isEqualTo("1");
            assertThat(item.getFee()).isEqualTo("30.00");
        });
        assertThat(itemWithId(reloaded, second.getId())).satisfies(item -> {
            assertThat(item.getServiceCount()).isEqualTo("2");
            assertThat(item.getFee()).isEqualTo("60.00");
        });
        assertThat(reloaded.getTotal()).isEqualByComparingTo("90.00");
        assertThat(auditedItemIds()).containsExactly(second.getId());
    }

    @Test
    void shouldKeepTheStoredLineAndAddAnother_whenANewRowRepeatsItsCode() {
        BillingONItem existing = persistItem("A007A", "1", "30.00", "O");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "30.00");
        postRow(1, "A007A", "2", "60.00");

        service.updateInvoice(loggedInInfo, request);
        BillingONCHeader1 reloaded = reloadWithItems();

        assertThat(reloaded.getBillingItems()).hasSize(2).allSatisfy(item -> assertThat(item.isActive()).isTrue());
        assertThat(itemWithId(reloaded, existing.getId())).satisfies(item -> {
            assertThat(item.getServiceCount()).isEqualTo("1");
            assertThat(item.getFee()).isEqualTo("30.00");
        });
        assertThat(reloaded.getBillingItems()).filteredOn(item -> !existing.getId().equals(item.getId()))
                .singleElement().satisfies(item -> {
                    assertThat(item.getServiceCount()).isEqualTo("2");
                    assertThat(item.getFee()).isEqualTo("60.00");
                });
        assertThat(reloaded.getTotal()).isEqualByComparingTo("90.00");
        assertThat(auditedItemIds()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseAndChangeNothing_whenARowNoLongerMatchesAStoredLine(boolean versioned) {
        BillingONItem line = persistItem("A007A", "1", "30.00", "O");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("comment", "corrected");
        request.setParameter("xml_diagnostic_detail", "250");
        request.removeParameter("correctionVersion");
        if (versioned) {
            request.setParameter("correctionVersion", currentVersion());
        }
        // The page was opened when the line was 2 units at 60.00.
        renderRow(0, "A007A", "2", "60.00");
        postRow(0, "A007A", "3", "60.00");

        assertThatThrownBy(() -> service.updateInvoice(loggedInInfo, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class, refusal -> {
                    if (versioned) {
                        assertThat(refusal.reason()).isEqualTo(BillingCorrectionRefusedException.Reason.INCOMPLETE_ROW);
                        assertThat(refusal.argument()).isEqualTo("1");
                    } else {
                        assertThat(refusal.reason()).isEqualTo(BillingCorrectionRefusedException.Reason.STALE);
                    }
                });
        BillingONCHeader1 reloaded = reloadWithItems();

        assertThat(itemWithId(reloaded, line.getId())).satisfies(item -> {
            assertThat(item.getServiceCount()).isEqualTo("1");
            assertThat(item.getFee()).isEqualTo("30.00");
        });
        assertThat(reloaded.getComment()).isEmpty();
        Mockito.verify(billRepoDao, Mockito.never()).createBillingONCHeader1Entry(Mockito.any(), Mockito.any());
        Mockito.verify(billRepoDao, Mockito.never()).createBillingONItemEntry(Mockito.any(), Mockito.any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"current", "unversioned", "duplicateCode", "storedUnits", "storedAmount",
            "missingEdit", "missingAmount", "changedCode", "mismatchedCode", "invalidUnits"})
    void shouldAcceptThinOriginalsOnlyForAnIdentifiableNullLine_whenTheFormOmitsBothOriginalAmounts(String shape) {
        String oldUnit = shape.equals("storedUnits") ? "1" : null;
        String oldFee = shape.equals("storedAmount") ? "20.00" : null;
        BillingONItem legacy = persistItem("A007A", oldUnit, oldFee, "O");
        if (shape.equals("duplicateCode")) {
            persistItem("A007A", "1", "30.00", "O");
            renderRow(1, "A007A", "1", "30.00");
        }
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        request.setParameter("xml_service_code1", "A007A");
        postRow(0, "A007A", "2", "40.00");
        request.removeParameter("correctionVersion");
        if (!shape.equals("unversioned")) {
            request.setParameter("correctionVersion", currentVersion());
        }
        if (shape.equals("missingEdit")) {
            request.removeParameter("billingunit0");
        } else if (shape.equals("missingAmount")) {
            request.removeParameter("billingamount0");
        } else if (shape.equals("changedCode")) {
            request.setParameter("servicecode0", "K005A");
        } else if (shape.equals("mismatchedCode")) {
            request.setParameter("xml_service_code1", "K005A");
        } else if (shape.equals("invalidUnits")) {
            request.setParameter("billingunit0", "abc");
        }

        if (shape.equals("current")) {
            service.updateInvoice(loggedInInfo, request);
            BillingONItem updated = itemWithId(reloadWithItems(), legacy.getId());
            assertThat(updated.getServiceCount()).isEqualTo("2");
            assertThat(updated.getFee()).isEqualTo("40.00");
        } else {
            assertThatThrownBy(() -> service.updateInvoice(loggedInInfo, request))
                    .isInstanceOfSatisfying(BillingCorrectionRefusedException.class,
                            refusal -> {
                                if (shape.equals("unversioned")) {
                                    assertThat(refusal.reason()).isEqualTo(BillingCorrectionRefusedException.Reason.STALE);
                                } else {
                                    assertThat(refusal.argument()).isEqualTo("1");
                                }
                            });
            BillingONItem unchanged = itemWithId(reloadWithItems(), legacy.getId());
            assertThat(unchanged.getServiceCount()).isEqualTo(oldUnit);
            assertThat(unchanged.getFee()).isEqualTo(oldFee);
            Mockito.verifyNoInteractions(billRepoDao);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPreserveEachRenderedLine_whenATwentyOneLineBillIsCorrected(boolean clearLast) {
        persistedHeader.setTotal(new BigDecimal("210.00"));
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("comment", "Corrected header");
        request.setParameter("xml_diagnostic_detail", "250");
        List<Integer> ids = new ArrayList<>();
        for (int slot = 0; slot < 21; slot++) {
            ids.add(persistItem("A007A", "1", "10.00", "O").getId());
            renderRow(slot, "A007A", "1", "10.00");
        }
        request.setParameter("correctionVersion", currentVersion());
        if (clearLast) {
            postRow(20, "", "", "");
        }

        service.updateInvoice(loggedInInfo, request);
        BillingONCHeader1 saved = reloadWithItems();

        assertThat(saved.getBillingItems()).hasSize(21);
        for (int slot = 0; slot < ids.size(); slot++) {
            BillingONItem line = itemWithId(saved, ids.get(slot));
            assertThat(line.getStatus()).isEqualTo(clearLast && slot == 20 ? "D" : "O");
            assertThat(line.getServiceCode()).isEqualTo("A007A");
            assertThat(line.getServiceCount()).isEqualTo("1");
            assertThat(line.getFee()).isEqualTo("10.00");
        }
        assertThat(saved.getComment()).isEqualTo("Corrected header");
        assertThat(saved.getTotal()).isEqualByComparingTo(clearLast ? "200.00" : "210.00");
        assertThat(auditedItemIds()).isEqualTo(clearLast ? List.of(ids.get(20)) : List.of());
    }

    @ParameterizedTest
    @ValueSource(strings = {"xml_service_code2", "xml_billing_unit2", "xml_billing_amount2",
            "servicecode1", "billingunit1", "billingamount1", "absent", "outOfRange", "malformedIndex", "leadingZero", "zeroOriginalIndex",
            "partialSpare", "spareAmount", "missingSpareUnits", "missingSpareAmount", "duplicate"})
    void shouldRefuseBeforeChangingAnyRecord_whenThePostedServiceRowsAreIncompleteOrUnsupported(String shape) {
        persistedHeader.setTotal(new BigDecimal("60.00"));
        BillingONItem first = persistItem("A007A", "1", "30.00", "O");
        BillingONItem second = persistItem("A007A", "1", "30.00", "O");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("comment", "Must not be saved");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "30.00");
        if (!shape.equals("absent")) {
            renderRow(1, "A007A", "1", "30.00");
            if (shape.equals("outOfRange")) {
                postRow(6, "K005A", "1", "50.00");
            } else if (shape.equals("malformedIndex")) {
                request.setParameter("servicecode99999999999", "K005A");
            } else if (shape.equals("leadingZero")) {
                request.setParameter("servicecode01", "K005A");
            } else if (shape.equals("zeroOriginalIndex")) {
                request.setParameter("xml_service_code0", "A007A");
            } else if (shape.equals("spareAmount")) {
                request.setParameter("xml_billing_amount3", "30.00");
            } else if (shape.equals("missingSpareUnits")) {
                request.setParameter("xml_service_code3", "");
                request.setParameter("xml_billing_amount3", "");
            } else if (shape.equals("missingSpareAmount")) {
                request.setParameter("xml_service_code3", "");
                request.setParameter("xml_billing_unit3", "");
            } else if (shape.equals("partialSpare")) {
                request.setParameter("xml_billing_unit3", "");
            } else if (shape.equals("duplicate")) {
                request.addParameter("servicecode1", "");
            } else {
                request.removeParameter(shape);
            }
        }

        assertThatThrownBy(() -> service.updateInvoice(loggedInInfo, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class, refusal ->
                        assertThat(refusal.messageKey()).isIn("billing.billingCorrection.refused.incompleteRow",
                                "billing.billingCorrection.refused.unsupportedRows"));
        BillingONCHeader1 unchanged = reloadWithItems();
        assertThat(unchanged.getComment()).isEmpty();
        assertThat(unchanged.getTotal()).isEqualByComparingTo("60.00");
        assertThat(unchanged.getBillingItems()).hasSize(2);
        assertThat(itemWithId(unchanged, first.getId()).getStatus()).isEqualTo("O");
        assertThat(itemWithId(unchanged, second.getId()).getStatus()).isEqualTo("O");
        Mockito.verifyNoInteractions(billRepoDao);
    }

    @Test
    void shouldSoftDeleteTheLine_whenACorrectionRemovesIt() {
        persistItem("A007A", "1", "30.00", "O");
        BillingONItem removed = persistItem("K005A", "1", "50.00", "O");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "30.00");
        renderRow(1, "K005A", "1", "50.00");
        // The user clears the K005A row.
        postRow(1, "", "", "");

        service.updateInvoice(loggedInInfo, request);
        BillingONCHeader1 reloaded = reloadWithItems();

        // The row stays, for audit, with status D.
        assertThat(itemWithId(reloaded, removed.getId())).satisfies(item -> {
            assertThat(item.getServiceCode()).isEqualTo("K005A");
            assertThat(item.getStatus()).isEqualTo("D");
        });
        assertThat(reloaded.getTotal()).isEqualByComparingTo("30.00");
        assertThat(auditedItemIds()).containsExactly(removed.getId());
    }

    @Test
    void shouldHideTheLinesAndKeepTheTotal_whenTheBillIsDeletedAndSavedAgain() {
        persistedHeader.setTotal(new BigDecimal("30.00"));
        BillingONItem line = persistItem("A007A", "1", "30.00", "O");
        prepareCorrection("HCP");
        request.setParameter("status", "D");
        request.setParameter("itemStatus0", "S");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "30.00");

        service.updateInvoice(loggedInInfo, request);
        BillingONCHeader1 deleted = reloadWithItems();

        assertThat(deleted.getStatus()).isEqualTo("D");
        assertThat(deleted.getTotal()).isEqualByComparingTo("30.00");
        assertThat(itemWithId(deleted, line.getId())).satisfies(item -> {
            assertThat(item.isDeleted()).isTrue();
            assertThat(item.getFee()).isEqualTo("30.00");
        });

        // A second save of the deleted bill (the page shows its recoverable lines) keeps its total.
        request.setParameter("comment", "second save");
        request.setParameter("correctionVersion", currentVersion());
        service.updateInvoice(loggedInInfo, request);
        BillingONCHeader1 savedAgain = reloadWithItems();

        assertThat(savedAgain.getStatus()).isEqualTo("D");
        assertThat(savedAgain.getComment()).isEqualTo("second save");
        assertThat(savedAgain.getTotal()).isEqualByComparingTo("30.00");
        assertThat(savedAgain.getBillingItems()).singleElement()
                .satisfies(item -> assertThat(item.isDeleted()).isTrue());
    }

    @Test
    void shouldRestoreTheLinesAndTotal_whenADeletedBillIsUndeleted() {
        persistedHeader.setTotal(new BigDecimal("30.00"));
        BillingONItem line = persistItem("A007A", "1", "30.00", "O");
        BillingONItem removed = persistItem("A007A", "1", "30.00", "D");
        prepareCorrection("HCP");
        request.setParameter("status", "D");
        request.setParameter("itemStatus0", "S");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "30.00");
        service.updateInvoice(loggedInInfo, request);
        BillingONCHeader1 deleted = reloadWithItems();
        assertThat(deleted.correctionItems()).singleElement()
                .satisfies(item -> assertThat(item.correctionStatus()).isEqualTo("S"));

        // Un-delete (D back to O), posting the rows the page shows.
        request.setParameter("status", "O");
        request.setParameter("correctionVersion", currentVersion());
        service.updateInvoice(loggedInInfo, request);
        BillingONCHeader1 restored = reloadWithItems();

        assertThat(restored.getStatus()).isEqualTo("O");
        assertThat(restored.getTotal()).isEqualByComparingTo("30.00");
        assertThat(itemWithId(restored, removed.getId()).isDeleted()).isTrue();
        assertThat(itemWithId(restored, line.getId())).satisfies(item -> {
            assertThat(item.getId()).isEqualTo(line.getId());
            assertThat(item.getStatus()).isEqualTo("S");
            assertThat(item.getServiceCount()).isEqualTo("1");
            assertThat(item.getFee()).isEqualTo("30.00");
        });
    }

    @Test
    void shouldSaveThePostedValues_whenTheStoredLineHasNullFields() {
        // A line imported from OSCAR 19 with NULL units, fee, diagnostic and service date.
        BillingONItem legacy = persistItem("A007A", null, null, "O");
        entityManager.createQuery("UPDATE BillingONItem i SET i.dx = NULL, i.serviceDate = NULL WHERE i.id = :id")
                .setParameter("id", legacy.getId()).executeUpdate();
        entityManager.clear();
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        // NULL renders as an empty value.
        renderRow(0, "A007A", "", "");
        postRow(0, "A007A", "2", "40.00");

        service.updateInvoice(loggedInInfo, request);
        BillingONCHeader1 reloaded = reloadWithItems();

        assertThat(itemWithId(reloaded, legacy.getId())).satisfies(item -> {
            assertThat(item.isActive()).isTrue();
            assertThat(item.getServiceCount()).isEqualTo("2");
            assertThat(item.getFee()).isEqualTo("40.00");
            assertThat(item.getDx()).isEqualTo("250");
            assertThat(item.getServiceDate()).isNotNull();
        });
        assertThat(reloaded.getTotal()).isEqualByComparingTo("40.00");
        Mockito.verify(billRepoDao).createBillingONItemEntry(Mockito.any(BillingONItem.class), Mockito.any());
    }

    @Test
    void shouldReplaceTheLine_whenARowsCodeIsChangedWithATypedAmount() {
        BillingONItem original = persistItem("A007A", "1", "30.00", "O");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "30.00");
        postRow(0, "K005A", "1", "45.00");

        service.updateInvoice(loggedInInfo, request);
        BillingONCHeader1 reloaded = reloadWithItems();

        // The A007A line keeps its values and is deleted; K005A is a new line at the typed amount.
        assertThat(itemWithId(reloaded, original.getId())).satisfies(item -> {
            assertThat(item.getServiceCode()).isEqualTo("A007A");
            assertThat(item.getFee()).isEqualTo("30.00");
            assertThat(item.getStatus()).isEqualTo("D");
        });
        assertThat(reloaded.getBillingItems()).filteredOn(BillingONItem::isActive).singleElement()
                .satisfies(item -> {
                    assertThat(item.getId()).isNotEqualTo(original.getId());
                    assertThat(item.getServiceCode()).isEqualTo("K005A");
                    assertThat(item.getServiceCount()).isEqualTo("1");
                    assertThat(item.getFee()).isEqualTo("45.00");
                });
        assertThat(reloaded.getTotal()).isEqualByComparingTo("45.00");
        // The deleted line's values before the deletion are in the audit trail; the new line is
        // its own record.
        assertThat(auditedItemIds()).containsExactly(original.getId());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void shouldRefuseBeforeDeletingALegacyItem_whenItsMissingServiceCodeIsNotReplaced(String editedCode) {
        BillingONItem original = persistItem(null, "1", "30.00", "O");
        prepareCorrection("HCP");
        request.setParameter("correctionVersion", currentVersion());
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "", "1", "30.00");
        postRow(0, editedCode, "1", "30.00");

        assertThatThrownBy(() -> service.updateInvoice(loggedInInfo, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(BillingCorrectionRefusedException.Reason.INCOMPLETE_ROW));
        BillingONItem stored = itemWithId(reloadWithItems(), original.getId());
        assertThat(stored.isActive()).isTrue();
        assertThat(stored.getFee()).isEqualTo("30.00");
        assertThat(auditedItemIds()).isEmpty();
    }

    @Test
    void shouldReplaceBlankServiceCode_whenTheRenderedVersionAndOriginalAmountsMatch() {
        persistItem(null, "1", "30.00");
        prepareCorrection("HCP");
        request.setParameter("correctionVersion", currentVersion());
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "", "1", "30.00");
        postRow(0, "K005A", "1", "45.00");
        service.updateInvoice(loggedInInfo, request);
        assertThat(reloadWithItems().getBillingItems()).filteredOn(BillingONItem::isActive)
                .extracting(BillingONItem::getServiceCode).containsExactly("K005A");
    }

    @Test
    void shouldRefuseBlankAmount_whenTheServiceIsAPercentagePremium() {
        persistItem("A007A", "1", "50.00");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "50.00");
        postRow(1, "E409A", "1", "");
        BillingService premium = datedCode("E409A", "ON", "2026-02-01", ".00");
        premium.setPercentage("0.10");
        when(billingServiceDao.findByServiceCodes(List.of("E409A"))).thenReturn(List.of(premium));
        assertThatThrownBy(() -> service.updateInvoice(loggedInInfo, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(BillingCorrectionRefusedException.Reason.ITEM_FEE_UNAVAILABLE));
    }

    @ParameterizedTest
    @CsvSource({"2026-03-31,true", "2026-04-01,false"})
    void shouldUseExclusiveScheduleTermination_whenPricingBlankCorrectionAmount(String date, boolean billable) {
        persistItem("A007A", "1", "30.00");
        BillingService fee = datedCode("A007A", "ON", "2026-02-01", "40.00");
        fee.setTerminationDate(java.sql.Date.valueOf("2026-04-01"));
        when(billingServiceDao.findByServiceCodes(List.of("A007A"))).thenReturn(List.of(fee));
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_appointment_date", date);
        renderRow(0, "A007A", "1", "30.00");
        postRow(0, "A007A", "1", "");

        if (billable) {
            service.updateInvoice(loggedInInfo, request);
        } else {
            assertThatThrownBy(() -> service.updateInvoice(loggedInInfo, request))
                    .isInstanceOfSatisfying(BillingCorrectionRefusedException.class,
                            refused -> assertThat(refused.reason()).isEqualTo(BillingCorrectionRefusedException.Reason.ITEM_FEE_UNAVAILABLE));
        }
        assertThat(reloadWithItems().getBillingItems()).singleElement()
                .satisfies(item -> assertThat(item.getFee()).isEqualTo(billable ? "40.00" : "30.00"));
    }

    @Test
    void shouldPriceTheNewCodeFromTheSchedule_whenARowsCodeIsChangedWithABlankAmount() {
        BillingONItem original = persistItem("A007A", "1", "30.00", "O");
        BillingService olderSameDay = datedCode("K005A", "ON", "2026-02-01", "45.00");
        olderSameDay.setBillingserviceNo(10);
        BillingService current = datedCode("K005A", "on", "2026-02-01", "50.00");
        current.setBillingserviceNo(20);
        when(billingServiceDao.findByServiceCodes(List.of("K005A"))).thenReturn(List.of(
                datedCode("K005A", "ON", "2026-05-01", "90.00"),
                datedCode("K005A", "BC", "2026-03-01", "70.00"),
                datedCode("K005A", null, "2026-02-02", "60.00"),
                olderSameDay,
                datedCode("K005A", "ON", "2026-02-01", "41.00"),
                datedCode("K005A", "ON", "2026-01-01", "40.00"),
                current));
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "30.00");
        postRow(0, "K005A", "2", "");

        service.updateInvoice(loggedInInfo, request);
        BillingONCHeader1 reloaded = reloadWithItems();

        assertThat(itemWithId(reloaded, original.getId()).getStatus()).isEqualTo("D");
        // 2 units of K005A at 50.00, priced once, never scaled from the A007A line's 30.00.
        assertThat(reloaded.getBillingItems()).filteredOn(BillingONItem::isActive).singleElement()
                .satisfies(item -> {
                    assertThat(item.getServiceCode()).isEqualTo("K005A");
                    assertThat(item.getServiceCount()).isEqualTo("2");
                    assertThat(item.getFee()).isEqualTo("100.00");
                });
        assertThat(reloaded.getTotal()).isEqualByComparingTo("100.00");
        assertThat(auditedItemIds()).containsExactly(original.getId());
    }

    @ParameterizedTest
    @ValueSource(strings = {"_ZZZZ", "K005A"})
    void shouldPriceTheNewestEligiblePrivateFee_whenTheCodeUsesThePrivateSchedule(String serviceCode) {
        persistItem("A007A", "1", "30.00");
        String provincialDate = serviceCode.startsWith("_") ? "2026-03-01" : null;
        when(billingServiceDao.findByServiceCodes(List.of(serviceCode))).thenReturn(List.of(
                datedCode(serviceCode, null, "2026-04-01", "25.00"),
                datedCode(serviceCode, "oN", provincialDate, "99.00"),
                datedCode(serviceCode, "BC", "2026-03-01", "70.00"),
                datedCode(serviceCode, null, "2026-01-01", "20.00"),
                datedCode(serviceCode, null, "2026-02-01", "22.00")));
        prepareCorrection("PAT");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "30.00");
        postRow(0, serviceCode, "2", "");

        service.updateInvoice(loggedInInfo, request);

        BillingONCHeader1 saved = reloadWithItems();
        assertThat(saved.getBillingItems()).filteredOn(BillingONItem::isActive).singleElement().satisfies(item -> {
            assertThat(item.getServiceCode()).isEqualTo(serviceCode);
            assertThat(item.getFee()).isEqualTo("44.00");
        });
        assertThat(saved.getTotal()).isEqualByComparingTo("44.00");
    }

    @Test
    void shouldKeepTheExactPrivateFee_whenResavingABlankAmountAlongsideAnOntarioCode() {
        BillingService privateFee = datedCode("_987A", null, "2026-02-01", "80.00");
        BillingService ontarioFee = datedCode("Z987A", "ON", "2026-02-01", "25.00");
        scheduleDao.persist(privateFee);
        scheduleDao.persist(ontarioFee);

        persistedHeader.setPayProgram("PAT");
        persistedHeader.setBillingDate(java.sql.Date.valueOf("2026-03-04"));
        persistedHeader.setTotal(new BigDecimal("105.00"));
        BillingONItem privateItem = persistItem("_987A", "1", "80.00", "O");
        BillingONItem ontarioItem = persistItem("Z987A", "1", "25.00", "O");
        prepareCorrection("PAT");
        request.setParameter("correctionVersion", currentVersion());
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "_987A", "1", "80.00");
        renderRow(1, "Z987A", "1", "25.00");
        postRow(0, "_987A", "1", "");

        var realPricingCorrection = new BillingCorrectionService(
                bPaymentDao, bCh1Dao, billExtDao, billingPaymentTypeDao, billRepoDao, providerDao, scheduleDao, org.mockito.Mockito.mock(BillingCorrectionAccessService.class));
        realPricingCorrection.updateInvoice(loggedInInfo, request);

        BillingONCHeader1 saved = reloadWithItems();
        assertThat(saved.getId()).isEqualTo(persistedHeader.getId());
        assertThat(saved.getBillingItems())
                .as("the original private and Ontario lines with their own schedule fees")
                .extracting(BillingONItem::getId, BillingONItem::getServiceCode, BillingONItem::getServiceCount,
                        BillingONItem::getFee, BillingONItem::getStatus)
                .containsExactlyInAnyOrder(
                        tuple(privateItem.getId(), "_987A", "1", "80.00", "O"),
                        tuple(ontarioItem.getId(), "Z987A", "1", "25.00", "O"));
        assertThat(saved.getTotal()).isEqualByComparingTo("105.00");
        assertThat(auditedItemIds()).isEmpty();
        assertThat(scheduleDao.findByServiceCodes(List.of("_987A", "Z987A")))
                .extracting(BillingService::getId, BillingService::getServiceCode, BillingService::getRegion,
                        BillingService::getValue)
                .containsExactlyInAnyOrder(
                        tuple(privateFee.getId(), "_987A", null, "80.00"),
                        tuple(ontarioFee.getId(), "Z987A", "ON", "25.00"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "invalid fee"})
    void shouldRefuseBlankAmount_whenTheStoredScheduleFeeCannotBeRead(String storedRate) {
        BillingONItem original = persistItem("A007A", "1", "30.00", "O");
        when(billingServiceDao.findByServiceCodes(List.of("K005A")))
                .thenReturn(List.of(datedCode("K005A", "ON", "2026-02-01", storedRate)));
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "30.00");
        postRow(0, "K005A", "2", "");

        assertThatThrownBy(() -> service.updateInvoice(loggedInInfo, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class, refusal -> {
                    assertThat(refusal.reason()).isEqualTo(BillingCorrectionRefusedException.Reason.ITEM_FEE_UNAVAILABLE);
                    assertThat(refusal.argument()).isEqualTo("K005A");
                });
        BillingONCHeader1 saved = reloadWithItems();
        assertThat(saved.getBillingItems()).singleElement().satisfies(item -> {
            assertThat(item.getId()).isEqualTo(original.getId());
            assertThat(item.isActive()).isTrue();
            assertThat(item.getFee()).isEqualTo("30.00");
        });
        assertThat(auditedItemIds()).isEmpty();
    }

    @Test
    void shouldReplaceTheLineAndAddAnother_whenRowOnesCodeIsChangedAndItsOldCodeIsAddedBelow() {
        BillingONItem original = persistItem("A007A", "1", "30.00", "O");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "30.00");
        // Row 1 is retyped in place as K005A; A007A is entered again in the empty row 2.
        postRow(0, "K005A", "1", "50.00");
        postRow(1, "A007A", "1", "30.00");

        service.updateInvoice(loggedInInfo, request);
        BillingONCHeader1 reloaded = reloadWithItems();

        assertThat(itemWithId(reloaded, original.getId()).getStatus()).isEqualTo("D");
        assertThat(reloaded.getBillingItems()).filteredOn(BillingONItem::isActive)
                .hasSize(2)
                .allSatisfy(item -> assertThat(item.getId()).isNotEqualTo(original.getId()))
                .extracting(BillingONItem::getServiceCode, BillingONItem::getFee)
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple("K005A", "50.00"),
                        org.assertj.core.groups.Tuple.tuple("A007A", "30.00"));
        assertThat(reloaded.getTotal()).isEqualByComparingTo("80.00");
        assertThat(auditedItemIds()).containsExactly(original.getId());
    }

    @Test
    void shouldAddANewLine_whenACorrectionAddsACode() {
        persistItem("A007A", "1", "30.00");
        prepareCorrection("HCP");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "30.00");
        // A row added on the page has no rendered values.
        postRow(1, "K005A", "1", "50.00");

        service.updateInvoice(loggedInInfo, request);
        BillingONCHeader1 reloaded = reloadWithItems();

        assertThat(reloaded.getBillingItems()).hasSize(2).allSatisfy(item -> assertThat(item.isActive()).isTrue());
        assertThat(reloaded.getBillingItems()).extracting(BillingONItem::getServiceCode)
                .containsExactlyInAnyOrder("A007A", "K005A");
        assertThat(reloaded.getTotal()).isEqualByComparingTo("80.00");
    }

    @Test
    void shouldRefuseTheCorrection_whenTheBillChangedAfterThePageWasRendered() {
        persistItem("A007A", "1", "30.00");
        prepareCorrection("HCP");
        String rendered = currentVersion();
        // Another window saves a comment after this page was opened.
        BillingONCHeader1 elsewhere = entityManager.find(BillingONCHeader1.class, persistedHeader.getId());
        elsewhere.setComment("other");
        entityManager.flush();
        entityManager.clear();
        postVersionedCorrection(rendered);

        assertThatThrownBy(() -> service.updateInvoice(loggedInInfo, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(BillingCorrectionRefusedException.Reason.STALE));

        assertThat(reloadWithItems().getComment()).isEqualTo("other");
        Mockito.verify(billRepoDao, Mockito.never()).createBillingONCHeader1Entry(Mockito.any(), Mockito.any());
        Mockito.verify(billRepoDao, Mockito.never()).createBillingONItemEntry(Mockito.any(), Mockito.any());
    }

    @Test
    void shouldRefuseAsStaleNotAsAMismatchedRow_whenAStaleFormsRowsAreAlsoOutOfDate() {
        BillingONItem line = persistItem("A007A", "1", "30.00", "O");
        prepareCorrection("HCP");
        String rendered = currentVersion();
        // Another window reprices the line, so the posted row matches no stored line either.
        BillingONItem elsewhere = entityManager.find(BillingONItem.class, line.getId());
        elsewhere.setFee("35.00");
        entityManager.flush();
        entityManager.clear();
        postVersionedCorrection(rendered);

        assertThatThrownBy(() -> service.updateInvoice(loggedInInfo, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(BillingCorrectionRefusedException.Reason.STALE));

        assertThat(itemWithId(reloadWithItems(), line.getId()).getFee()).isEqualTo("35.00");
        Mockito.verify(billRepoDao, Mockito.never()).createBillingONCHeader1Entry(Mockito.any(), Mockito.any());
    }

    @Test
    void shouldSaveTheCorrection_whenTheVersionMatches() {
        persistItem("A007A", "1", "30.00");
        prepareCorrection("HCP");
        postVersionedCorrection(currentVersion());
        request.setParameter("comment", "fixed");

        assertThat(service.updateInvoice(loggedInInfo, request)).isEqualTo("submitClose");

        assertThat(reloadWithItems().getComment()).isEqualTo("fixed");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {" "})
    void shouldRefuseUnversionedCorrection_beforeWriting(String version) {
        persistItem("A007A", "1", "30.00");
        prepareCorrection("HCP");
        postVersionedCorrection(version);
        request.setParameter("comment", "fixed");

        assertThatThrownBy(() -> service.updateInvoice(loggedInInfo, request))
                .isInstanceOf(BillingCorrectionRefusedException.class);
        assertThat(reloadWithItems().getComment()).isNotEqualTo("fixed");
    }

    @Test
    void shouldSaveTheCorrection_whenAPaymentWasAddedAfterThePageWasRendered() {
        // The user records a payment in the Payments window while the page is open: paid, the
        // payment row and the payment extension rows change, and none of them is a conflict.
        persistItem("A007A", "1", "30.00");
        prepareCorrection("HCP");
        String rendered = currentVersion();
        MockHttpServletRequest payment = new MockHttpServletRequest();
        payment.setPreferredLocales(List.of(Locale.CANADA));
        payment.setParameter("billing_no", String.valueOf(persistedHeader.getId()));
        payment.setParameter("amtPaid", "10.00");
        payment.setParameter("payMethod", String.valueOf(persistedPaymentType.getId()));
        payment.setParameter("payType", "P");
        service.addThirdPartyPayment(loggedInInfo, payment);
        entityManager.flush();
        entityManager.clear();
        assertThat(currentVersion()).isEqualTo(rendered);
        postVersionedCorrection(rendered);
        request.setParameter("comment", "fixed");

        assertThat(service.updateInvoice(loggedInInfo, request)).isEqualTo("submitClose");

        BillingONCHeader1 reloaded = reloadWithItems();
        assertThat(reloaded.getComment()).isEqualTo("fixed");
        assertThat(reloaded.getPaid()).isEqualByComparingTo("10.00");
    }

    @Test
    void shouldRefuseTheSecondPost_whenTheSameCorrectionFormIsPostedTwice() {
        persistItem("A007A", "1", "30.00");
        prepareCorrection("HCP");
        postVersionedCorrection(currentVersion());
        request.setParameter("comment", "first");
        assertThat(service.updateInvoice(loggedInInfo, request)).isEqualTo("submitClose");
        entityManager.flush();
        entityManager.clear();

        // The second click of Save posts the same rendering again.
        assertThatThrownBy(() -> service.updateInvoice(loggedInInfo, request))
                .isInstanceOfSatisfying(BillingCorrectionRefusedException.class,
                        refused -> assertThat(refused.reason()).isEqualTo(BillingCorrectionRefusedException.Reason.STALE));

        BillingONCHeader1 reloaded = reloadWithItems();
        assertThat(reloaded.getComment()).isEqualTo("first");
        Mockito.verify(billRepoDao, Mockito.times(1)).createBillingONCHeader1Entry(Mockito.any(), Mockito.any());
        assertThat(reloaded.getBillingItems()).filteredOn(BillingONItem::isActive)
                .extracting(BillingONItem::getServiceCode, BillingONItem::getFee)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("A007A", "30.00"));
        assertNoPaymentRowsForHeader();
    }

    /** Posts a change to the unit count only, leaving the rendered amount unchanged. */
    private void postUnitCorrection(String storedUnits, String newUnits, String amount) {
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", storedUnits, amount);
        request.setParameter("billingunit0", newUnits);
    }

    /**
     * Gives the header one active item, and the header fields a real claim always stores, so a
     * save that keeps the status compares every header field.
     */
    private static BillingService datedCode(String code, String region, String effectiveDate, String value) {
        BillingService row = new BillingService();
        row.setServiceCode(code);
        row.setRegion(region);
        row.setBillingserviceDate(effectiveDate == null ? null : java.sql.Date.valueOf(effectiveDate));
        row.setValue(value);
        row.setGstFlag(false);
        row.setSliFlag(false);
        return row;
    }

    private void persistItem(String serviceCode, String units, String fee) {
        persistItem(serviceCode, units, fee, "O");
    }

    /**
     * Gives the header one item with the given status. Callable more than once: each call merges
     * the header back first, because the previous call cleared the persistence context.
     *
     * @return the persisted item, whose id identifies it after a reload
     */
    private BillingONItem persistItem(String serviceCode, String units, String fee, String status) {
        persistedHeader.setRefNum("");
        persistedHeader.setManReview("");
        persistedHeader.setComment("");
        persistedHeader.setLocation("P1");
        persistedHeader.setProvince("ON");
        persistedHeader = entityManager.merge(persistedHeader);
        BillingONItem item = new BillingONItem();
        item.setCh1Id(persistedHeader.getId());
        item.setServiceCode(serviceCode);
        item.setServiceCount(units);
        item.setFee(fee);
        item.setDx("250");
        item.setServiceDate(java.sql.Date.valueOf("2026-03-04"));
        item.setStatus(status);
        persistedHeader.addBillingItem(item);
        entityManager.flush();
        entityManager.clear();
        return item;
    }

    /**
     * Renders slot {@code index} as the correction page does for a stored line: the hidden
     * original values (numbered from 1) and the edited fields (numbered from 0), both set to the
     * line's stored values. A test then changes the edited fields with {@link #postRow}.
     */
    private void renderRow(int index, String serviceCode, String units, String amount) {
        request.setParameter("xml_service_code" + (index + 1), serviceCode);
        request.setParameter("xml_billing_unit" + (index + 1), units);
        request.setParameter("xml_billing_amount" + (index + 1), amount);
        postRow(index, serviceCode, units, amount);
    }

    /** Posts the edited values of one service row; a row with no {@link #renderRow} is new. */
    private void postRow(int index, String serviceCode, String units, String amount) {
        request.setParameter("servicecode" + index, serviceCode);
        request.setParameter("billingunit" + index, units);
        request.setParameter("billingamount" + index, amount);
    }

    /**
     * The version the correction page renders for the stored bill: the bill reloaded with its
     * items and its three extension rows, as {@code BillingOnCorrectionRenderComposer} reads them.
     */
    private String currentVersion() {
        entityManager.flush();
        entityManager.clear();
        BillingONCHeader1 h = bCh1Dao.findWithItems(persistedHeader.getId());
        return BillingOnCorrectionVersion.of(h, billExtDao.getBillTo(h), billExtDao.getDueDate(h),
                billExtDao.getUseBillTo(h));
    }

    /**
     * Posts the one stored A007A line unchanged (1 unit, 30.00, diagnostic 250) with status O and
     * the given {@code correctionVersion}; {@code null} posts none.
     */
    private void postVersionedCorrection(String version) {
        request.removeParameter("correctionVersion");
        request.setParameter("status", "O");
        request.setParameter("xml_diagnostic_detail", "250");
        renderRow(0, "A007A", "1", "30.00");
        if (version != null) {
            request.setParameter("correctionVersion", version);
        }
    }

    /** Reloads the bill with its items, deleted ones included. */
    private BillingONCHeader1 reloadWithItems() {
        entityManager.flush();
        entityManager.clear();
        return bCh1Dao.findWithItems(persistedHeader.getId());
    }

    /** Ids of the lines whose old values were written to the audit trail. */
    private List<Integer> auditedItemIds() {
        ArgumentCaptor<BillingONItem> audited = ArgumentCaptor.forClass(BillingONItem.class);
        Mockito.verify(billRepoDao, Mockito.atLeast(0)).createBillingONItemEntry(audited.capture(), Mockito.any());
        return audited.getAllValues().stream().map(BillingONItem::getId).toList();
    }

    private static BillingONItem itemWithId(BillingONCHeader1 bill, Integer id) {
        return bill.getBillingItems().stream().filter(item -> id.equals(item.getId())).findFirst()
                .orElseThrow(() -> new AssertionError("no item " + id));
    }

    @Test
    void shouldCommitAndClose_whenSubmitButtonIsAbsent() {
        persistedHeader.setPayProgram("HCP");
        prepareCorrection("HCP");
        request.removeParameter("submit");
        assertThat(service.updateInvoice(loggedInInfo, request)).isEqualTo("submitClose");
        entityManager.flush();
        entityManager.clear();
        assertThat(bCh1Dao.find(persistedHeader.getId()).getStatus()).isEqualTo("S");
    }

    private void prepareCorrection(String payProgram) {
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setOhipNo("123456");
        provider.setRmaNo("0001");
        when(providerDao.getProvider("999998")).thenReturn(provider);
        request.setPreferredLocales(List.of(Locale.CANADA));
        request.setParameter("xml_billing_no", String.valueOf(persistedHeader.getId()));
        request.setParameter("correctionVersion", currentVersion());
        request.setParameter("status", "S");
        request.setParameter("oldStatus", "O");
        request.setParameter("payProgram", payProgram);
        request.setParameter("xml_appointment_date", "2026-03-04");
        request.setParameter("xml_vdate", "");
        request.setParameter("rdohip", "");
        request.setParameter("visittype", "00");
        request.setParameter("clinic_ref_code", "0001");
        request.setParameter("provider_no", "999998");
        request.setParameter("comment", "");
        request.setParameter("site", "");
        request.setParameter("hc_type", "ON");
        request.setParameter("xml_slicode", "P1");
        request.setParameter("submit", "Save");
    }

    private void assertNoPaymentRowsForHeader() {
        hibernateTemplate.flush();
        entityManager.clear();
        List<BillingONPayment> payments = entityManager
                .createQuery("FROM BillingONPayment p WHERE p.billingNo = :id", BillingONPayment.class)
                .setParameter("id", persistedHeader.getId())
                .getResultList();
        assertThat(payments)
                .as("rejected payment must not leave any BillingONPayment row behind")
                .isEmpty();
    }

    private BillingONCHeader1 createAndPersistHeader(int demoNo, String providerNo) {
        BillingONCHeader1 h = new BillingONCHeader1();
        h.setHeaderId(0);
        h.setDemographicNo(demoNo);
        h.setProviderNo(providerNo);
        h.setStatus("O");
        h.setBillingDate(new Date());
        h.setBillingTime(new Date());
        h.setPayProgram("HCP");
        h.setVisitType("00");
        h.setTotal(new BigDecimal("50.00"));
        h.setPaid(new BigDecimal("0.00"));
        h.setApptProviderNo(providerNo);
        h.setCreator(providerNo);
        h.setAppointmentNo(0);
        h.setFaciltyNum("0001");
        entityManager.persist(h);
        entityManager.flush();
        return h;
    }

    private BillingPaymentType createAndPersistPaymentType(String name) {
        BillingPaymentType pt = new BillingPaymentType();
        pt.setPaymentType(name);
        entityManager.persist(pt);
        entityManager.flush();
        return pt;
    }

    @ParameterizedTest
    @CsvSource({"NL,NL", "NF,NF", "AB,AB", "ON,ON", "NL,OT"})
    void shouldKeepDiagnosesWithTheirLinesAndSaveSelectedProvince_whenFeeChangesOnReorderedForm(
            String storedProvince, String selectedProvince) {
        persistedHeader.setPayProgram("RMB");
        persistedHeader.setTotal(new BigDecimal("80.00"));
        BillingONItem first = persistItem("A007A", "1", "30.00", "O");
        BillingONItem second = persistItem("K005A", "1", "50.00", "O");
        BillingONCHeader1 invoice = reloadWithItems();
        invoice.setProvince(storedProvince);
        invoice.correctionItems().getFirst().setDx("7159");
        invoice.correctionItems().getLast().setDx("7150");
        prepareCorrection("RMB");
        request.setParameter("status", "O");
        request.setParameter("hc_type", selectedProvince);
        request.setParameter("xml_diagnostic_detail", "7150");
        renderRow(0, "K005A", "1", "50.00");
        renderRow(1, "A007A", "1", "30.00");
        request.setParameter("billingamount1", "31.00");

        service.updateInvoice(loggedInInfo, request);

        BillingONCHeader1 saved = reloadWithItems();
        assertThat(saved.getProvince()).isEqualTo(selectedProvince);
        assertThat(saved.getTotal()).isEqualByComparingTo("81.00");
        assertThat(saved.correctionItems())
                .extracting(BillingONItem::getId, BillingONItem::getDx, BillingONItem::getFee)
                .containsExactly(tuple(first.getId(), "7159", "31.00"), tuple(second.getId(), "7150", "50.00"));
    }
}
