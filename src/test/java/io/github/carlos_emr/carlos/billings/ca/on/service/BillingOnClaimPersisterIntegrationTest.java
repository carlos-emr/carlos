/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.billing.CA.BillingPatientNameLoader;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimHeaderDto;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimItemDto;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONItemDao;
import io.github.carlos_emr.carlos.commn.dao.BillingOnTransactionDao;
import io.github.carlos_emr.carlos.commn.dao.BillingOnItemPaymentDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.BillingOnItemPayment;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Integration coverage for {@code BillingOnClaimPersister} across its multi-table write workflow. */
@DisplayName("BillingOnClaimPersister integration")
@Tag("integration")
@Tag("billing")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@ContextConfiguration(locations = "classpath:test-billing-on-claim-persister-context.xml")
class BillingOnClaimPersisterIntegrationTest extends CarlosTestBase {

    @Autowired
    private BillingOnClaimPersister persister;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private BillingONCHeader1Dao headerDao;

    @Autowired
    private BillingONExtDao extDao;

    @Autowired
    private BillingONPaymentDao paymentDao;

    @Autowired
    private BillingOnItemPaymentDao itemPaymentDao;

    @Autowired private BillingONItemDao itemDao;
    @Autowired private BillingOnTransactionDao transactionDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @org.junit.jupiter.api.BeforeEach
    void authorizeFixturePatient() {
        var manager = applicationContext.getBean(io.github.carlos_emr.carlos.managers.DemographicManager.class);
        var patient = new io.github.carlos_emr.carlos.commn.model.Demographic();
        patient.setLastName("Fixture"); patient.setFirstName("Patient");
        org.mockito.Mockito.when(manager.getDemographic(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(700001))).thenReturn(patient);
    }

    private BillingPatientNameLoader patientNames() {
        return new BillingPatientNameLoader(applicationContext.getBean(io.github.carlos_emr.carlos.managers.DemographicManager.class));
    }

    @org.junit.jupiter.api.AfterEach
    void clearFixtureAuthorization() {
        org.mockito.Mockito.reset(applicationContext.getBean(io.github.carlos_emr.carlos.managers.DemographicManager.class));
    }

    @Test
    void shouldRollbackExtPaymentAndItemPaymentRows_whenAmountValidationFails() {
        // Run setup/assertions in their own transactions so the integration
        // test can observe committed database state before and after rollback.
        // BillingClaimItemDto eagerly validates amount fields in its compact
        // constructor, so a malformed item-paid value is unreachable through
        // the DTO API. The persister still validates the request-level
        // {@code total_discount} via BillingMoney.parseOptionalNonNegativeAmount
        // upfront — that is the @Transactional abort path verified here.
        TransactionTemplate tx = readCommittedTransactions();
        int billingNo = tx.execute(status -> createHeader());
        try {
            Map<String, String> values = new HashMap<>();
            values.put("demographic_no", "700001");
            values.put("total_payment", "100.00");
            // Inject a malformed amount that the persister rejects upfront
            // (BillingMoney.parseOptionalNonNegativeAmount throws on non-numeric
            // input). The persister design aborts BEFORE any BillingONExt rows
            // are written, so the rollback verification confirms the
            // unit-of-work boundary holds.
            values.put("total_discount", "not-money");
            values.put("payMethod", "1");

            ArrayList<Object> envelope = new ArrayList<>();
            envelope.add(headerDto(billingNo));
            envelope.add(List.of(
                    itemDto("5001", "25.00"),
                    itemDto("5002", "10.00")));

            assertThatThrownBy(() -> persister.add3rdBillExt(values, billingNo, envelope))
                    .isInstanceOf(BillingValidationException.class)
                    .hasMessageContaining("malformed");

            tx.executeWithoutResult(status -> {
                assertThat(count("BillingONExt", "billingNo", billingNo)).isZero();
                assertThat(count("BillingONPayment", "billingNo", billingNo)).isZero();
                assertThat(count("BillingOnItemPayment", "ch1Id", billingNo)).isZero();
                assertThat(count("BillingOnTransaction", "ch1Id", billingNo)).isZero();
            });
        } finally {
            tx.executeWithoutResult(status ->
                    entityManager.createQuery("DELETE FROM BillingONCHeader1 h WHERE h.id = :id")
                            .setParameter("id", billingNo)
                            .executeUpdate());
        }
    }

    @Test
    void shouldPreserveInvoiceDetails_whenItsCreationPaymentIsReversed() {
        TransactionTemplate tx = readCommittedTransactions();
        int billingNo = tx.execute(status -> createHeader());
        try {
            Map<String, String> metadata = Map.of("billTo", "FAKE Payer & Co", "remitTo", "FAKE Clinic", "total", "105.00",
                    "provider_no", "999998", "gst", "5.00");
            int paymentId = tx.execute(status -> {
                BillingONCHeader1 invoice = headerDao.find(billingNo);
                invoice.setTotal(new BigDecimal("105.00"));
                invoice.setPaid(new BigDecimal("105.00"));
                invoice.setStatus("S");
                BillingClaimItemDto item = itemDto(null, "105.00").withClaimHeaderId(String.valueOf(billingNo))
                        .withFee("100.00").withServiceDate("2026-05-01").withStatus("S");
                int itemId = persister.addOneItemRecord(item);
                var fields = new HashMap<>(metadata);
                fields.put("demographic_no", "700001");
                fields.put("total_payment", "105.00");
                fields.put("total_discount", "0.00");
                fields.put("payMethod", "1");
                var envelope = new ArrayList<Object>();
                envelope.add(headerDto(billingNo).withStatus("S"));
                envelope.add(new ArrayList<>(List.of(item.withId(String.valueOf(itemId)))));
                assertThat(persister.add3rdBillExt(fields, billingNo, envelope)).isTrue();
                entityManager.flush();
                return paymentDao.find3rdPartyPayments(billingNo).getFirst();
            });

            Map<String, BillingONExt> before = tx.execute(status -> {
                List<BillingONExt> rows = extDao.getClaimExtItems(billingNo);
                assertThat(rows).hasSize(9).allSatisfy(row -> assertThat(row.getPaymentId()).isEqualTo(paymentId));
                assertThat(extValues(rows)).containsAllEntriesOf(metadata)
                        .containsEntry("payment", "105.00").containsEntry("discount", "0.00")
                        .containsEntry("payMethod", "1").containsKey("payDate");
                assertThat(count("BillingOnItemPayment", "ch1Id", billingNo)).isEqualTo(1);
                return rows.stream().collect(java.util.stream.Collectors.toMap(BillingONExt::getKeyVal, row -> row));
            });

            var deleted = tx.execute(status -> deletionService().deletePayment(paymentId));
            assertThat(deleted).isEqualTo(new BillingPaymentDeletionService.DeletedPayment(billingNo, 700001));
            tx.executeWithoutResult(status -> {
                entityManager.clear();
                List<BillingONExt> current = extDao.getClaimExtItems(billingNo);
                assertThat(extValues(current)).containsAllEntriesOf(metadata)
                        .containsEntry("payment", "0.00").containsEntry("refund", "0.00")
                        .doesNotContainKeys("payDate", "payMethod");
                assertThat(current).allSatisfy(row -> assertThat(row.getPaymentId()).isNull());
                for (BillingONExt row : current) {
                    if (metadata.containsKey(row.getKeyVal())) {
                        BillingONExt original = before.get(row.getKeyVal());
                        assertThat(row.getId()).isEqualTo(original.getId());
                        assertThat(row.getDateTime()).isEqualTo(original.getDateTime());
                        assertThat(row.getDemographicNo()).isEqualTo(original.getDemographicNo());
                        assertThat(row.getStatus()).isEqualTo(original.getStatus());
                    }
                }
                assertThat(paymentDao.find(paymentId)).isNull();
                assertThat(count("BillingOnItemPayment", "ch1Id", billingNo)).isZero();
                assertThat(count("BillingOnTransaction", "ch1Id", billingNo)).isEqualTo(1);
                BillingONCHeader1 invoice = headerDao.find(billingNo);
                assertThat(invoice.getTotal()).isEqualByComparingTo("105.00");
                assertThat(invoice.getPaid()).isEqualByComparingTo("0.00");
                assertThat(extDao.getBillTo(invoice).getValue()).isEqualTo(metadata.get("billTo"));
                assertThat(extDao.getAccountVal(billingNo, BillingONExtDao.KEY_TOTAL)).isEqualByComparingTo("105.00");
            });
        } finally {
            tx.executeWithoutResult(status -> cleanupInvoice(billingNo));
        }
    }

    @Test
    void shouldKeepLaterAccountValues_whenImportedPaymentCarriesOlderMetadata() {
        TransactionTemplate tx = readCommittedTransactions();
        int billingNo = tx.execute(status -> createHeader());
        try {
            int[] payments = tx.execute(status -> {
                BillingONCHeader1 invoice = headerDao.find(billingNo);
                invoice.setPaid(new BigDecimal("70.00"));
                int first = legacyPayment(invoice, "40.00");
                int second = legacyPayment(invoice, "30.00");
                linkedExt(billingNo, first, "remitTo", "FAKE Obsolete Remit Address");
                linkedExt(billingNo, second, "remitTo", "FAKE Later Remit Address");
                extDao.setExtItem(billingNo, 700001, BillingONExtDao.KEY_TOTAL, "100.00", new Date(), '1');
                linkedExt(billingNo, first, "total", "200.00");
                extDao.setExtItem(billingNo, 700001, BillingONExtDao.KEY_PAY_METHOD, "2", new Date(), '1');
                linkedExt(billingNo, first, "payMethod", "1");
                linkedExt(billingNo, first, "billTo", "FAKE Preserved Payer");
                entityManager.flush();
                return new int[]{first, second};
            });

            tx.executeWithoutResult(status -> deletionService().deletePayment(payments[0]));
            tx.executeWithoutResult(status -> {
                entityManager.clear();
                assertThat(paymentDao.find(payments[0])).isNull();
                assertThat(paymentDao.find(payments[1])).isNotNull();
                assertThat(headerDao.find(billingNo).getPaid()).isEqualByComparingTo("30.00");
                assertThat(extDao.getAccountVal(billingNo, BillingONExtDao.KEY_PAYMENT)).isEqualByComparingTo("30.00");
                assertThat(extDao.getAccountVal(billingNo, BillingONExtDao.KEY_TOTAL)).isEqualByComparingTo("100.00");
                assertThat(extDao.getClaimExtItem(billingNo, null, BillingONExtDao.KEY_PAY_METHOD).getValue()).isEqualTo("2");
                assertThat(extDao.getClaimExtItem(billingNo, null, "remitTo").getValue()).isEqualTo("FAKE Later Remit Address");
                assertThat(extDao.getClaimExtItem(billingNo, null, "billTo").getValue()).isEqualTo("FAKE Preserved Payer");
                List<BillingONExt> rows = extDao.getClaimExtItems(billingNo);
                assertThat(rows).extracting(BillingONExt::getPaymentId).doesNotContain(payments[0]);
                assertThat(extValues(rows.stream()
                        .filter(row -> java.util.Objects.equals(row.getPaymentId(), payments[1])).toList()))
                        .containsExactlyInAnyOrderEntriesOf(Map.of("payment", "30.00", "remitTo", "FAKE Later Remit Address"));
            });
        } finally {
            tx.executeWithoutResult(status -> cleanupInvoice(billingNo));
        }
    }

    enum InvalidPaymentLink {
        FOREIGN_ALLOCATION_INVOICE, FOREIGN_ALLOCATED_ITEM, UNKNOWN_POSITIVE_ITEM,
        NO_ALLOCATION_OWNER, FOREIGN_EXTENSION, NULL_EXTENSION_OWNER, ZERO_EXTENSION_OWNER
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(InvalidPaymentLink.class)
    void shouldCommitNoChangesInEitherInvoice_whenPaymentHasUnownedLinks(InvalidPaymentLink fault) {
        TransactionTemplate tx = readCommittedTransactions();
        var invoices = tx.execute(status -> List.of(createInvoiceWithPayment(), createInvoiceWithPayment()));
        var first = invoices.getFirst();
        var second = invoices.getLast();
        try {
            tx.executeWithoutResult(status -> {
                switch (fault) {
                    case FOREIGN_ALLOCATION_INVOICE -> allocation(first.payment(), second.bill(), first.item());
                    case FOREIGN_ALLOCATED_ITEM -> allocation(first.payment(), first.bill(), second.item());
                    case UNKNOWN_POSITIVE_ITEM -> allocation(first.payment(), first.bill(), Integer.MAX_VALUE);
                    case NO_ALLOCATION_OWNER -> allocation(first.payment(), 0, 0);
                    case FOREIGN_EXTENSION -> linkedExt(second.bill(), first.payment(), "remitTo", "FAKE on other invoice");
                    case NULL_EXTENSION_OWNER -> {
                        var extension = linkedExt(first.bill(), first.payment(), "remitTo", "FAKE unknown owner");
                        entityManager.flush();
                        entityManager.createNativeQuery("update billing_on_ext set billing_no=null where id=:id")
                                .setParameter("id", extension.getId()).executeUpdate();
                    }
                    case ZERO_EXTENSION_OWNER -> linkedExt(0, first.payment(), "remitTo", "FAKE zero owner");
                }
            });
            var before = tx.execute(status -> invoices.stream().map(this::invoiceState).toList());

            // There is no outer rollback to cover a stray update. A caller handling this business
            // refusal could commit its transaction without either invoice changing.
            tx.executeWithoutResult(status -> {
                var service = deletionService();
                var payment = first.payment();
                assertThatThrownBy(() -> service.deletePayment(payment))
                        .isInstanceOf(BillingValidationException.class)
                        .hasMessageContaining(fault.name().contains("EXTENSION") ? "extension records" : "item allocations");
            });

            var after = tx.execute(status -> invoices.stream().map(this::invoiceState).toList());
            assertThat(after).usingRecursiveComparison().isEqualTo(before);
        } finally {
            tx.executeWithoutResult(status -> invoices.forEach(this::cleanupOwnedFixture));
        }
    }

    @Test
    void shouldDeleteOwnedLegacyAllocations_whenTheirOtherStoredLinkProvesOwnership() {
        TransactionTemplate tx = readCommittedTransactions();
        var first = tx.execute(status -> createInvoiceWithPayment());
        try {
            tx.executeWithoutResult(status -> {
                allocation(first.payment(), first.bill(), 0);
                allocation(first.payment(), 0, first.item());
            });

            tx.executeWithoutResult(status -> deletionService().deletePayment(first.payment()));

            tx.executeWithoutResult(status -> {
                assertThat(paymentDao.find(first.payment())).isNull();
                assertThat(itemPaymentDao.getItemsByPaymentId(first.payment())).isEmpty();
                assertThat(extDao.getClaimExtItem(first.bill(), null, "billTo")).isNotNull();
            });
        } finally {
            tx.executeWithoutResult(status -> cleanupOwnedFixture(first));
        }
    }

    enum ConcurrentPayment {
        ADDITIONAL_RECEIPT, REFUND
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(ConcurrentPayment.class)
    void shouldUseTheCurrentLedger_whenAnOrdinaryPaymentWriteCommitsBeforeTheReversal(ConcurrentPayment operation)
            throws Exception {
        var transactions = readCommittedTransactions();
        var original = transactions.execute(status -> createModernInvoiceWithPayment());
        try {
            var savedFirst = new CountDownLatch(1);
            var reversalAskedForLock = new CountDownLatch(1);
            BillingPaymentDeletionService reversal = transactionalDeletion(reversalAskedForLock);
            var writer = new TransactionTemplate(transactionManager);
            writer.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);

            try (var pool = Executors.newFixedThreadPool(2)) {
                var payment = pool.submit(() -> writer.executeWithoutResult(status -> {
                    saveAdditionalPayment(original, operation);
                    savedFirst.countDown();
                    await(reversalAskedForLock);
                }));
                await(savedFirst);
                var deletion = pool.submit(() -> {
                    try {
                        assertThat(reversal.deletePayment(original.payment()).billingNo()).isEqualTo(original.bill());
                        return "deleted";
                    } catch (BillingValidationException refusal) {
                        return refusal.getMessage();
                    }
                });
                payment.get(12, TimeUnit.SECONDS);
                assertThat(deletion.get(12, TimeUnit.SECONDS)).isEqualTo(operation == ConcurrentPayment.ADDITIONAL_RECEIPT
                        ? "deleted" : "Delete the refunds recorded after this payment first.");
            }

            transactions.executeWithoutResult(status -> {
                String paid = operation == ConcurrentPayment.ADDITIONAL_RECEIPT ? "30.00" : "10.00";
                assertThat(headerDao.find(original.bill()).getPaid()).isEqualByComparingTo(paid);
                assertThat(extDao.getAccountVal(original.bill(), BillingONExtDao.KEY_PAYMENT)).isEqualByComparingTo(paid);
                var payments = paymentDao.find3rdPartyPaymentsByBillingNo(original.bill());
                if (operation == ConcurrentPayment.ADDITIONAL_RECEIPT) {
                    assertThat(payments).singleElement().satisfies(row -> {
                        assertThat(row.getId()).isNotEqualTo(original.payment());
                        assertThat(row.getTotal_payment()).isEqualByComparingTo("30.00");
                        assertThat(itemPaymentDao.getItemsByPaymentId(row.getId())).hasSize(1);
                    });
                } else {
                    assertThat(payments).hasSize(2).extracting(BillingONPayment::getId).contains(original.payment());
                    assertThat(extDao.getAccountVal(original.bill(), BillingONExtDao.KEY_REFUND)).isEqualByComparingTo("30.00");
                }
            });
        } finally {
            transactions.executeWithoutResult(status -> cleanupOwnedFixture(original));
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldRecheckTheLockedInvoice_whenTwoReversalsOverlap(boolean sameReceipt) throws Exception {
        var transactions = readCommittedTransactions();
        var original = transactions.execute(status -> createModernInvoiceWithPayment());
        try {
            int secondPayment = transactions.execute(status -> {
                saveAdditionalPayment(original, ConcurrentPayment.ADDITIONAL_RECEIPT);
                return paymentDao.find3rdPartyPayments(original.bill()).stream()
                        .filter(id -> id != original.payment()).findFirst().orElseThrow();
            });
            var firstDeleted = new CountDownLatch(1);
            var secondAskedForLock = new CountDownLatch(1);
            BillingPaymentDeletionService first = transactionalDeletion(null);
            BillingPaymentDeletionService second = transactionalDeletion(secondAskedForLock);

            try (var pool = Executors.newFixedThreadPool(2)) {
                var firstResult = pool.submit(() -> transactions.execute(status -> {
                    var deleted = first.deletePayment(original.payment());
                    firstDeleted.countDown();
                    await(secondAskedForLock);
                    return deleted;
                }));
                await(firstDeleted);
                var secondResult = pool.submit(() -> {
                    try {
                        return second.deletePayment(sameReceipt ? original.payment() : secondPayment);
                    } catch (BillingPaymentDeletionService.PaymentNotFoundException _) {
                        return null;
                    }
                });
                assertThat(firstResult.get(12, TimeUnit.SECONDS).billingNo()).isEqualTo(original.bill());
                var deleted = secondResult.get(12, TimeUnit.SECONDS);
                if (sameReceipt) {
                    assertThat(deleted).isNull();
                } else {
                    assertThat(deleted.billingNo()).isEqualTo(original.bill());
                }
            }

            transactions.executeWithoutResult(status -> {
                String paid = sameReceipt ? "30.00" : "0.00";
                assertThat(headerDao.find(original.bill()).getPaid()).isEqualByComparingTo(paid);
                assertThat(extDao.getAccountVal(original.bill(), BillingONExtDao.KEY_PAYMENT)).isEqualByComparingTo(paid);
                assertThat(paymentDao.find3rdPartyPayments(original.bill()))
                        .containsExactlyElementsOf(sameReceipt ? List.of(secondPayment) : List.of());
                assertThat(itemPaymentDao.getItemsByPaymentId(original.payment())).isEmpty();
            });
        } finally {
            transactions.executeWithoutResult(status -> cleanupOwnedFixture(original));
        }
    }

    @Test
    void shouldRefuseAnAmbientRepeatableReadTransaction_whenTheDeletionCannotChangeItsIsolation() {
        var transactions = readCommittedTransactions();
        var original = transactions.execute(status -> createModernInvoiceWithPayment());
        try {
            var stale = new TransactionTemplate(transactionManager);
            stale.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
            assertThatThrownBy(() -> stale.executeWithoutResult(status ->
                    transactionalDeletion(null).deletePayment(original.payment())))
                    .isInstanceOf(BillingValidationException.class)
                    .hasMessageContaining("current view of the invoice");
            transactions.executeWithoutResult(status -> {
                assertThat(paymentDao.find(original.payment())).isNotNull();
                assertThat(headerDao.find(original.bill()).getPaid()).isEqualByComparingTo("40.00");
            });
        } finally {
            transactions.executeWithoutResult(status -> cleanupOwnedFixture(original));
        }
    }

    private PaymentFixture createModernInvoiceWithPayment() {
        var original = createInvoiceWithPayment();
        paymentDao.find(original.payment()).setTotal_payment(new BigDecimal("40.00"));
        return original;
    }

    private void saveAdditionalPayment(PaymentFixture invoice, ConcurrentPayment operation) {
        var thirdParty = new BillingThirdPartyService(null, null, extDao, null,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class), transactionManager);
        var regularWriter = new BillingPaymentSaveService(headerDao, extDao, itemDao, paymentDao,
                itemPaymentDao, transactionDao, thirdParty);
        var money = new BigDecimal("30.00");
        boolean refund = operation == ConcurrentPayment.REFUND;
        var line = new BillingPaymentSaveService.Line(invoice.item(), refund ? "refund" : "payment", money, BigDecimal.ZERO);
        regularWriter.saveThirdPartyPayment(new BillingPaymentSaveService.Command(invoice.bill(), new Date(), "999998", 1, "1",
                refund ? BigDecimal.ZERO : money, BigDecimal.ZERO, refund ? money : BigDecimal.ZERO,
                BigDecimal.ZERO, null, List.of(line)));
    }

    private BillingPaymentDeletionService transactionalDeletion(CountDownLatch whenLockRequested) {
        BillingONCHeader1Dao headers = headerDao;
        if (whenLockRequested != null) {
            headers = (BillingONCHeader1Dao) Proxy.newProxyInstance(BillingONCHeader1Dao.class.getClassLoader(),
                    new Class<?>[]{BillingONCHeader1Dao.class}, (proxy, method, args) -> {
                        if (method.getName().equals("findForUpdate")) {
                            whenLockRequested.countDown();
                        }
                        try {
                            return method.invoke(headerDao, args);
                        } catch (InvocationTargetException failure) {
                            throw failure.getCause();
                        }
                    });
        }
        var factory = new ProxyFactory(new BillingPaymentDeletionService(paymentDao, headers, extDao, itemPaymentDao));
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactionManager, new AnnotationTransactionAttributeSource()));
        return (BillingPaymentDeletionService) factory.getProxy();
    }

    private static void await(CountDownLatch signal) {
        try {
            assertThat(signal.await(10, TimeUnit.SECONDS)).as("concurrent transaction reached its lock checkpoint").isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Concurrent database test was interrupted", interrupted);
        }
    }

    @Test
    void shouldPreserveTheExistingExtension_whenItsLegacyKeyIsNull() {
        TransactionTemplate tx = readCommittedTransactions();
        var owned = tx.execute(status -> createInvoiceWithPayment());
        try {
            int extensionId = tx.execute(status ->
                    linkedExt(owned.bill(), owned.payment(), null, "FAKE legacy metadata").getId());

            tx.executeWithoutResult(status -> deletionService().deletePayment(owned.payment()));

            tx.executeWithoutResult(status -> {
                assertThat(paymentDao.find(owned.payment())).isNull();
                BillingONExt retained = extDao.find(extensionId);
                assertThat(retained).isNotNull();
                assertThat(retained.getBillingNo()).isEqualTo(owned.bill());
                assertThat(retained.getPaymentId()).isNull();
                assertThat(retained.getKeyVal()).isNull();
                assertThat(retained.getValue()).isEqualTo("FAKE legacy metadata");
            });
        } finally {
            tx.executeWithoutResult(status -> cleanupOwnedFixture(owned));
        }
    }

    private PaymentFixture createInvoiceWithPayment() {
        int billingNo = createHeader();
        var invoice = headerDao.find(billingNo);
        invoice.setPaid(new BigDecimal("40.00"));
        var item = new BillingONItem();
        item.setCh1Id(billingNo);
        item.setStatus("O");
        item.setFee("100.00");
        item.setServiceCount("01");
        item.setServiceCode("A001A");
        item.setServiceDate(new Date());
        entityManager.persist(item);
        int paymentId = legacyPayment(invoice, "40.00");
        linkedExt(billingNo, paymentId, "billTo", "FAKE bill address");
        allocation(paymentId, billingNo, item.getId());
        return new PaymentFixture(billingNo, paymentId, item.getId());
    }

    private void allocation(int payment, int invoice, int item) {
        var allocation = new BillingOnItemPayment();
        allocation.setBillingOnPaymentId(payment);
        allocation.setCh1Id(invoice);
        allocation.setBillingOnItemId(item);
        allocation.setPaid(new BigDecimal("40.00"));
        allocation.setPaymentTimestamp(new java.sql.Timestamp(System.currentTimeMillis()));
        entityManager.persist(allocation);
    }

    private List<?> invoiceState(PaymentFixture invoice) {
        return List.of(
                headerDao.find(invoice.bill()).getPaid(),
                entityManager.createQuery("""
                        select p.id, p.total_payment, p.total_refund, p.total_discount, p.total_credit
                        from BillingONPayment p where p.billingNo = :id order by p.id
                        """, Object[].class).setParameter("id", invoice.bill()).getResultList(),
                entityManager.createQuery("""
                        select a.id, a.ch1Id, a.billingOnItemId, a.paid, a.refund, a.discount, a.credit
                        from BillingOnItemPayment a where a.billingOnPaymentId = :id order by a.id
                        """, Object[].class).setParameter("id", invoice.payment()).getResultList(),
                entityManager.createQuery("""
                        select e.id, e.billingNo, e.keyVal, e.value, e.status, e.paymentId
                        from BillingONExt e where e.billingNo = :bill or e.paymentId = :payment order by e.id
                        """, Object[].class).setParameter("bill", invoice.bill())
                        .setParameter("payment", invoice.payment()).getResultList(),
                entityManager.createQuery("""
                        select entry.id, entry.content, entry.data from OscarLog entry
                        where entry.contentId = :bill and entry.content = 'billing' and entry.action = 'delete'
                        order by entry.id
                        """, Object[].class).setParameter("bill", String.valueOf(invoice.bill())).getResultList());
    }

    private void cleanupOwnedFixture(PaymentFixture invoice) {
        entityManager.createQuery("delete from BillingOnItemPayment where billingOnPaymentId = :id")
                .setParameter("id", invoice.payment()).executeUpdate();
        entityManager.createQuery("delete from BillingONExt where paymentId = :id")
                .setParameter("id", invoice.payment()).executeUpdate();
        cleanupInvoice(invoice.bill());
    }

    private record PaymentFixture(int bill, int payment, int item) {}

    private int legacyPayment(BillingONCHeader1 invoice, String paid) {
        BillingONPayment payment = new BillingONPayment();
        payment.setBillingNo(invoice.getId());
        payment.setBillingOnCheader1(invoice);
        payment.setPaymentDate(new Date());
        entityManager.persist(payment);
        linkedExt(invoice.getId(), payment.getId(), "payment", paid);
        return payment.getId();
    }

    private BillingONExt linkedExt(int billingNo, int paymentId, String key, String value) {
        BillingONExt ext = new BillingONExt();
        ext.setBillingNo(billingNo);
        ext.setDemographicNo(700001);
        ext.setPaymentId(paymentId);
        ext.setKeyVal(key);
        ext.setValue(value);
        ext.setDateTime(new Date());
        entityManager.persist(ext);
        return ext;
    }

    private Map<String, String> extValues(List<BillingONExt> rows) {
        return rows.stream().collect(java.util.stream.Collectors.toMap(BillingONExt::getKeyVal, BillingONExt::getValue));
    }

    private TransactionTemplate readCommittedTransactions() {
        var transactions = new TransactionTemplate(transactionManager);
        transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return transactions;
    }

    private BillingPaymentDeletionService deletionService() {
        return new BillingPaymentDeletionService(paymentDao, headerDao, extDao, itemPaymentDao);
    }

    private void cleanupInvoice(int billingNo) {
        for (String query : List.of(
                "delete from BillingOnTransaction where ch1Id=:id",
                "delete from BillingOnItemPayment where ch1Id=:id",
                "delete from BillingONExt where billingNo=:id",
                "delete from BillingONPayment where billingNo=:id",
                "delete from BillingONItem where ch1Id=:id",
                "delete from BillingONCHeader1 where id=:id")) {
            entityManager.createQuery(query).setParameter("id", billingNo).executeUpdate();
        }
    }

    private int createHeader() {
        BillingONCHeader1 h = new BillingONCHeader1();
        h.setHeaderId(0);
        h.setDemographicNo(700001);
        h.setProviderNo("999998");
        h.setStatus("O");
        h.setBillingDate(new Date());
        h.setBillingTime(new Date());
        h.setPayProgram("PAT");
        h.setVisitType("00");
        h.setTotal(new BigDecimal("100.00"));
        h.setPaid(new BigDecimal("0.00"));
        h.setApptProviderNo("999998");
        h.setCreator("999998");
        h.setAppointmentNo(0);
        h.setFaciltyNum("0001");
        entityManager.persist(h);
        entityManager.flush();
        return h.getId();
    }

    private BillingClaimHeaderDto headerDto(int billingNo) {
        BillingClaimHeaderDto header = new BillingClaimHeaderDto();
        header = header.withId(String.valueOf(billingNo));
        header = header.withCreator("999998");
        header = header.withDemographicNo("700001");
        header = header.withBillingDate("2026-05-01");
        header = header.withAdmissionDate("");
        header = header.withComment("");
        header = header.withClinic("");
        header = header.withFacilityNumber("0001");
        header = header.withManualReview("");
        header = header.withPayProgram("PAT");
        header = header.withProviderNo("999998");
        header = header.withProvince("ON");
        header = header.withReferralNumber("");
        header = header.withLocation("");
        header = header.withStatus("O");
        header = header.withVisitType("00");
        return header;
    }

    private BillingClaimItemDto itemDto(String id, String paid) {
        BillingClaimItemDto item = new BillingClaimItemDto();
        item = item.withId(id);
        item = item.withDiscount("0.00");
        item = item.withPaid(paid);
        item = item.withRefund("0.00");
        item = item.withServiceCode("A001A");
        item = item.withFee("25.00");
        item = item.withServiceNumber("1");
        item = item.withDx("001");
        return item;
    }

    private long count(String entityName, String fieldName, int billingNo) {
        return entityManager
                .createQuery("SELECT COUNT(e) FROM " + entityName + " e WHERE e." + fieldName + " = :billingNo",
                        Long.class)
                .setParameter("billingNo", billingNo)
                .getSingleResult();
    }
    @Test
    @Transactional
    void shouldPersistClaimPayeeAndPaymentMethod_inSeparateColumns() {
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.getSession().setAttribute("user", "999998");
        Map<String, String> inputs = Map.ofEntries(
                Map.entry("xml_billtype", "PAT"), Map.entry("demographic_no", "700001"),
                Map.entry("demographic_name", "Conflicting,RequestLabel"), Map.entry("demographic_dob", "1980-01-01"),
                Map.entry("hin", "1234567890"), Map.entry("ver", "ZZ"), Map.entry("hc_type", "ON"),
                Map.entry("xml_provider", "999998|123456"), Map.entry("xml_location", "0001|Clinic"),
                Map.entry("xml_visittype", "00|Clinic"), Map.entry("service_date", "2026-05-01"),
                Map.entry("total", "0.00"), Map.entry("total_payment", "0.00"),
                Map.entry("totalItem", "0"), Map.entry("payMethod", "123"), Map.entry("submit", "Save"),
                Map.entry("apptProvider_no", "999998"), Map.entry("site", ""));
        inputs.forEach(request::setParameter);
        var submissionService = new BillingClaimSubmissionService(persister,
                org.mockito.Mockito.mock(BillingOnLookupService.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class), patientNames());
        var submission = submissionService.getSubmission(request, BillingClaimSubmissionService.Payment.AS_ENTERED);
        int id = persister.addOneClaimHeaderRecord(submission.header());
        var values = new HashMap<String, String>();
        values.put("demographic_no", "700001");
        values.put("payMethod", "123");
        values.put("total_payment", "0.00");
        values.put("total_discount", "0.00");
        var envelope = new ArrayList<Object>();
        envelope.add(submission.header().withId(String.valueOf(id)));
        envelope.add(List.of());
        assertThat(persister.add3rdBillExt(values, id, envelope)).isTrue();
        hibernateTemplate.flush();
        entityManager.flush();
        entityManager.clear();
        assertThat(entityManager.find(BillingONCHeader1.class, id).getPayee()).isEqualTo("P");
        assertThat(entityManager.find(BillingONCHeader1.class, id).getDemographicName()).isEqualTo("Fixture, Patient");
        assertThat(entityManager.createQuery("SELECT p.paymentTypeId FROM BillingONPayment p WHERE p.billingNo=:id", Integer.class)
                .setParameter("id", id).getSingleResult()).isEqualTo(123);
        assertThat(entityManager.createQuery("SELECT e.value FROM BillingONExt e WHERE e.billingNo=:id AND e.keyVal='payMethod'", String.class)
                .setParameter("id", id).getSingleResult()).isEqualTo("123");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"0.00", "10.00", "60.00"})
    @Transactional
    void shouldPersistConsistentSettlement_whenReviewActionHasDiscount(String firstDiscount) {
        var codeDao = applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class);
        for (String code : List.of("_SETTLE_1", "_SETTLE_2")) {
            var fee = new io.github.carlos_emr.carlos.commn.model.BillingService();
            fee.setServiceCode(code);
            fee.setBillingserviceDate(java.sql.Date.valueOf("2026-01-01"));
            fee.setTerminationDate(java.sql.Date.valueOf("2027-01-01"));
            codeDao.persist(fee);
        }
        hibernateTemplate.flush();
        entityManager.flush();
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.getSession().setAttribute("user", "999998");
        Map<String, String> inputs = Map.ofEntries(
                Map.entry("xml_billtype", "PAT"), Map.entry("demographic_no", "700001"),
                Map.entry("demographic_name", "Conflicting,RequestLabel"), Map.entry("demographic_dob", "1980-01-01"),
                Map.entry("hin", "1234567890"), Map.entry("ver", "ZZ"), Map.entry("hc_type", "ON"),
                Map.entry("xml_provider", "999998|123456"), Map.entry("xml_location", "0001|Clinic"),
                Map.entry("xml_visittype", "00|Clinic"), Map.entry("service_date", "2026-05-01"),
                Map.entry("total", "100.00"), Map.entry("gstBilledTotal", "100.00"),
                Map.entry("total_payment", "0.00"), Map.entry("total_discount", "0.00"),
                Map.entry("totalItem", "2"), Map.entry("payMethod", "123"), Map.entry("submit", "Suivant"),
                Map.entry("apptProvider_no", "999998"),
                Map.entry("site", ""), Map.entry("xserviceCode_0", "_SETTLE_1"),
                Map.entry("percCodeSubtotal_0", "60.00"), Map.entry("discount_0", firstDiscount),
                Map.entry("xserviceCode_1", "_SETTLE_2"), Map.entry("percCodeSubtotal_1", "40.00"),
                Map.entry("discount_1", "5.00"));
        inputs.forEach(request::setParameter);
        var service = new BillingClaimSubmissionService(persister,
                org.mockito.Mockito.mock(BillingOnLookupService.class), codeDao, patientNames());
        var saved = service.saveBillingWithExtAndPayee(
                service.getSubmission(request, BillingClaimSubmissionService.Payment.IN_FULL), request, "PAT", "Fixture payee",
                BillingClaimSubmissionService.Payment.IN_FULL);
        assertThat(saved.saved()).isTrue();
        int id = saved.billingId();
        hibernateTemplate.flush();
        entityManager.flush();
        entityManager.clear();
        BigDecimal discount = new BigDecimal(firstDiscount).add(new BigDecimal("5.00"));
        BigDecimal paid = new BigDecimal("100.00").subtract(discount);
        var header = entityManager.find(BillingONCHeader1.class, id);
        assertThat(header.getStatus()).isEqualTo("S");
        assertThat(header.getPaid()).isEqualByComparingTo(paid);
        assertThat(header.getTotal()).isEqualByComparingTo("100.00");
        var payments = entityManager.createQuery(
                "SELECT p FROM BillingONPayment p WHERE p.billingNo=:id",
                io.github.carlos_emr.carlos.commn.model.BillingONPayment.class).setParameter("id", id).getResultList();
        assertThat(payments).hasSize(1);
        var payment = payments.getFirst();
        assertThat(payment.getTotal_payment()).isEqualByComparingTo(paid);
        assertThat(payment.getTotal_discount()).isEqualByComparingTo(discount);
        assertThat(payment.getPaymentTypeId()).isEqualTo(123);
        var items = entityManager.createQuery(
                "SELECT p FROM BillingOnItemPayment p WHERE p.ch1Id=:id ORDER BY p.billingOnItemId",
                io.github.carlos_emr.carlos.commn.model.BillingOnItemPayment.class).setParameter("id", id).getResultList();
        assertThat(items).hasSize(2);
        assertThat(items.getFirst().getPaid()).isEqualByComparingTo(new BigDecimal("60.00").subtract(new BigDecimal(firstDiscount)));
        assertThat(items.getLast().getPaid()).isEqualByComparingTo("35.00");
        assertThat(items).allSatisfy(item -> assertThat(item.getBillingOnPaymentId()).isEqualTo(payment.getId()));
        assertThat(entityManager.createQuery(
                "SELECT e.value FROM BillingONExt e WHERE e.billingNo=:id AND e.keyVal='payment'", String.class)
                .setParameter("id", id).getSingleResult()).isEqualTo(paid.toPlainString());
        assertThat(entityManager.createQuery(
                "SELECT e.value FROM BillingONExt e WHERE e.billingNo=:id AND e.keyVal='discount'", String.class)
                .setParameter("id", id).getSingleResult()).isEqualTo(discount.toPlainString());
        var transactions = entityManager.createQuery(
                "SELECT t FROM BillingOnTransaction t WHERE t.ch1Id=:id",
                io.github.carlos_emr.carlos.commn.model.BillingOnTransaction.class).setParameter("id", id).getResultList();
        assertThat(transactions).hasSize(2).allSatisfy(t -> {
            assertThat(t.getStatus()).isEqualTo("S");
            assertThat(t.getPaymentId()).isEqualTo(payment.getId());
        });
        assertThat(transactions.stream().map(t -> t.getServiceCodePaid()).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo(paid);
    }

}
